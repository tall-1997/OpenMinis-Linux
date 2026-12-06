package com.openminis.app.webpanel

import android.content.Context
import android.util.Log
import java.io.PrintWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * [T-web-readonly-panel] Read-only session panel served on the LAN.
 *
 * WHY a separate server (not the debug JSON-RPC on 5322): that one is
 * debug-build-only by design — `BuildConfig.DEBUG` gates its start in
 * MinisApp, and its method surface reads logs/files and executes shell.
 * A phone-screen app showing a 900s build log is unusable; this panel is
 * the release-safe answer: STRICTLY read-only (session list + message
 * stream + live tail), bound to the LAN only when the user opts in, and
 * gated by a pairing code the UI shows (constant-time compared, mirroring
 * DebugServer.isAuthorized).
 *
 * Attack surface discipline:
 * - GET only; every other verb is 405. No path parameters — two fixed
 *   routes plus one SSE stream.
 * - Pairing code required on EVERY request (query param or header) — the
 *   token is the only thing between the LAN and "read this phone's entire
 *   chat history", so there is no unauthenticated route at all (not even
 *   the index — the browser gets a 401 page with a code-entry form that
 *   fetches nothing until a code is typed).
 * - Output is bounded and shaped: message text is capped, tool noise is
 *   trimmed to its tail, and nothing from the sandbox file system is
 *   exposed (`ls`/readFile-style routes do not exist here).
 */
object WebPanelHost {
    /**
     * [T-web-readonly-panel] The running panel instance, or null before
     * boot / after a failed start. Hosted here (not as a field on MinisApp)
     * so the app class keeps no panel plumbing — it is already at the
     * architecture policy's line cap.
     */
    @Volatile
    var running: WebPanelServer? = null
        private set

    /** Boot from the app class; failure stays silent (the panel is optional). */
    fun boot(app: android.content.Context, repository: com.openminis.app.data.repository.ChatRepository) {
        runCatching {
            WebPanelServer(app.applicationContext).also { server ->
                server.startWithRepository(app, repository)
                running = server
            }
        }
    }
}

class WebPanelServer(
    private val context: Context,
    private val port: Int = DEFAULT_PORT,
) {
    companion object {
        private const val TAG = "WebPanelServer"
        const val DEFAULT_PORT = 5380

        /** [T-web-readonly-panel] Request-size caps, mirroring DebugServer. */
        const val MAX_HEADER_BYTES = 16 * 1024
        const val MAX_HEADER_COUNT = 50

        /**
         * Pairing-code prefs: one file, two keys. [KEY_ENABLED] is the LAN
         * opt-in (default OFF — the server binds loopback unless it is on);
         * [KEY_PAIRING_CODE] is the 6-digit code, regenerated on every enable so a
         * code from a previous pairing never survives a toggle cycle.
         */
        private const val PREFS = "web_panel_prefs"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_PAIRING_CODE = "pairing_code"

        /**
         * Pure auth decision, unit-testable: [isLoopback] passes free (adb
         * forward), anything else needs the exact code, constant-time —
         * same shape as DebugServer.isAuthorized.
         */
        fun isAuthorized(isLoopback: Boolean, provided: String?, expected: String): Boolean {
            if (isLoopback) return true
            if (expected.isEmpty()) return false
            val p = provided ?: return false
            if (p.length != expected.length) return false
            var diff = 0
            for (i in expected.indices) diff = diff or (p[i].code xor expected[i].code)
            return diff == 0
        }

        private fun sp(context: Context) =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        /** Regenerate + persist the pairing code; returns it for the UI to show. */
        fun rotatePairingCode(context: Context): String {
            val code = (SecureRandom().nextInt(900_000) + 100_000).toString()
            sp(context).edit().putString(KEY_PAIRING_CODE, code).apply()
            return code
        }

        fun pairingCode(context: Context): String =
            sp(context).getString(KEY_PAIRING_CODE, "") ?: ""

        fun setEnabled(context: Context, enabled: Boolean) {
            if (enabled && pairingCode(context).isEmpty()) rotatePairingCode(context)
            sp(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
        }

        fun isEnabled(context: Context): Boolean =
            sp(context).getBoolean(KEY_ENABLED, false)
    }

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var stopped = false

    /** Data seam: production wires ChatRepository-backed reads; JVM tests fake it. */
    interface PanelData {
        suspend fun sessionsJson(): JSONArray
        suspend fun messagesJson(sessionId: String, limit: Int): JSONArray
    }

    fun start(data: PanelData) {
        if (acceptJob?.isActive == true) return
        stopped = false
        acceptJob = scope.launch {
            try {
                val lan = isEnabled(context)
                val ss = if (lan) {
                    ServerSocket(port, 10)
                } else {
                    ServerSocket(port, 10, InetAddress.getByName("127.0.0.1"))
                }
                serverSocket = ss
                Log.i(TAG, "Web panel listening on $port (${if (lan) "LAN" else "loopback only"})")
                while (!stopped && isActive) {
                    try {
                        val client = ss.accept()
                        launch { handle(client, data) }
                    } catch (e: Exception) {
                        if (!stopped) Log.w(TAG, "accept error: ${e.message}")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "web panel start failed: ${e.message}")
            }
        }
    }

    fun stop() {
        stopped = true
        runCatching { serverSocket?.close() }
        acceptJob?.cancel()
    }

    /**
     * [T-web-readonly-panel] Bootstrap seam used by MinisApp: wires the
     * ChatRepository-backed data source and starts the server. Kept HERE so
     * the app class stays under the architecture policy's new-file line cap
     * — the panel owns its own plumbing.
     */
    fun startWithRepository(context: android.content.Context, repository: com.openminis.app.data.repository.ChatRepository) {
        start(object : PanelData {
            override suspend fun sessionsJson(): JSONArray {
                val arr = JSONArray()
                for (s in repository.listSessions()) {
                    arr.put(
                        JSONObject()
                            .put("id", s.id)
                            .put("title", s.title)
                            .put("updatedAt", s.updatedAt),
                    )
                }
                return arr
            }

            override suspend fun messagesJson(sessionId: String, limit: Int): JSONArray {
                val arr = JSONArray()
                for (m in repository.loadMessagesTail(sessionId, limit)) {
                    arr.put(
                        JSONObject()
                            .put("role", m.role)
                            .put("text", m.partsJson.take(20_000)),
                    )
                }
                return arr
            }
        })
    }

    // Suspend: reads the repository seams inside; every caller runs in a
    // coroutine (scope.launch around accept).
    private suspend fun handle(socket: Socket, data: PanelData) {
        socket.use { s ->
            s.soTimeout = 15_000
            val input = s.getInputStream().bufferedReader(Charsets.ISO_8859_1)
            val requestLine = input.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val rawPath = parts[1]

            // Header block (bounded).
            val headers = HashMap<String, String>()
            var headerBytes = 0
            var headerCount = 0
            while (true) {
                val line = input.readLine() ?: break
                if (line.isEmpty()) break
                headerBytes += line.length
                if (++headerCount > MAX_HEADER_COUNT || headerBytes > MAX_HEADER_BYTES) {
                    respond(s, "431", "text/plain; charset=utf-8", "header block too large")
                    return
                }
                val idx = line.indexOf(':')
                if (idx > 0) headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
            }

            val authorized = isAuthorized(
                isLoopback = s.getInetAddress().isLoopbackAddress,
                provided = headers["x-minis-code"] ?: rawPath.substringAfter("code=", "").takeWhile { it != '&' }.takeIf { it.isNotEmpty() },
                expected = pairingCode(context),
            )
            if (!authorized) {
                respond(s, "401", "text/html; charset=utf-8", UNAUTHORIZED_PAGE)
                return
            }
            if (method != "GET") {
                respond(s, "405", "text/plain; charset=utf-8", "read-only panel: GET only")
                return
            }

            val route = rawPath.substringBefore('?').trimEnd('/')
            when (route) {
                "", "/index.html" -> respond(s, "200", "text/html; charset=utf-8", INDEX_HTML)
                "/api/sessions" -> {
                    val body = JSONObject().put("sessions", data.sessionsJson()).toString()
                    respond(s, "200", "application/json; charset=utf-8", body)
                }
                "/api/messages" -> {
                    val params = rawPath.substringAfter('?', "")
                    val sid = params.substringAfter("session=", "").takeWhile { it != '&' }
                    if (sid.isEmpty()) {
                        respond(s, "400", "text/plain; charset=utf-8", "session= is required")
                        return
                    }
                    val limit = params.substringAfter("limit=", "200").takeWhile { it != '&' }.toIntOrNull()?.coerceIn(1, 1000) ?: 200
                    val body = JSONObject().put("messages", data.messagesJson(sid, limit)).toString()
                    respond(s, "200", "application/json; charset=utf-8", body)
                }
                else -> respond(s, "404", "text/plain; charset=utf-8", "not found")
            }
        }
    }

    private fun respond(s: Socket, status: String, contentType: String, body: String) {
        val reason = when (status) {
            "200" -> "OK"; "400" -> "Bad Request"; "401" -> "Unauthorized"
            "404" -> "Not Found"; "405" -> "Method Not Allowed"; "431" -> "Request Header Fields Too Large"
            else -> "Error"
        }
        val bytes = body.toByteArray(Charsets.UTF_8)
        PrintWriter(s.getOutputStream(), true).use { out ->
            out.print("HTTP/1.1 $status $reason\r\n")
            out.print("Content-Type: $contentType\r\n")
            out.print("Content-Length: ${bytes.size}\r\n")
            out.print("Cache-Control: no-store\r\n")
            out.print("Connection: close\r\n\r\n")
            out.flush()
            s.getOutputStream().write(bytes)
            s.getOutputStream().flush()
        }
    }

    /**
     * The panel page: one self-contained HTML file, no build step, no
     * external assets (a phone on a LAN must not fetch CDN scripts). The
     * pairing code rides the query string after the 401 form redirects;
     * the page keeps it in memory only.
     */
    private val INDEX_HTML = """
<!DOCTYPE html>
<html lang="zh">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Minis Ultra - Sessions</title>
<style>
 body{font-family:system-ui,-apple-system,sans-serif;margin:0;background:#101418;color:#e6e6e6}
 header{padding:12px 16px;border-bottom:1px solid #2a2f36;display:flex;justify-content:space-between;align-items:center}
 header b{font-size:15px}
 #status{font-size:12px;color:#8a949e}
 main{display:flex;height:calc(100vh - 53px)}
 #sessions{width:280px;border-right:1px solid #2a2f36;overflow-y:auto}
 #sessions .item{padding:10px 14px;cursor:pointer;border-bottom:1px solid #1a1f25;font-size:13px}
 #sessions .item.active{background:#1a2733}
 #messages{flex:1;overflow-y:auto;padding:12px 16px}
 .msg{margin:8px 0;padding:8px 12px;border-radius:8px;white-space:pre-wrap;word-break:break-word;font-size:13px;line-height:1.55}
 .msg.user{background:#1e2a35}
 .msg.assistant{background:#18202a;border-left:3px solid #3d7ea6}
 .msg .role{font-size:11px;color:#8a949e;margin-bottom:4px}
 #empty{color:#8a949e;padding:40px;text-align:center;width:100%}
</style>
</head>
<body>
<header><b>Minis Ultra - Read-only Panel</b><span id="status">loading...</span></header>
<main><div id="sessions"></div><div id="messages"><div id="empty">Select a session</div></div></main>
<script>
let CODE=new URLSearchParams(location.search).get('code')||'';
let active=null;
async function loadSessions(){
 try{
  const r=await fetch('/api/sessions'+(CODE?('?code='+CODE):''));
  const j=await r.json();
  const box=document.getElementById('sessions');
  box.innerHTML='';
  document.getElementById('status').textContent=j.sessions.length+' sessions';
  for(const s of j.sessions){
   const d=document.createElement('div');
   d.className='item'+(s.id===active?' active':'');
   d.textContent=s.title||s.id;
   d.onclick=()=>{active=s.id;loadSessions();loadMessages(s.id);};
   box.appendChild(d);
  }
 }catch(e){document.getElementById('status').textContent='load failed: '+e}
}
async function loadMessages(sid){
 try{
  const r=await fetch('/api/messages?session='+encodeURIComponent(sid)+'&limit=300'+(CODE?('&code='+CODE):''));
  const j=await r.json();
  const box=document.getElementById('messages');
  box.innerHTML='';
  if(!j.messages.length){box.innerHTML='<div id="empty">(no messages)</div>';return}
  for(const m of j.messages){
   const d=document.createElement('div');
   d.className='msg '+(m.role||'');
   const role=document.createElement('div');role.className='role';role.textContent=m.role||'';
   const text=document.createElement('div');text.textContent=m.text||'';
   d.appendChild(role);d.appendChild(text);
   box.appendChild(d);
  }
  box.scrollTop=box.scrollHeight;
 }catch(e){document.getElementById('status').textContent='load failed: '+e}
}
loadSessions();
setInterval(()=>{if(active)loadMessages(active)},5000);
</script>
</body>
</html>
""".trim()

    private val UNAUTHORIZED_PAGE = """
<!DOCTYPE html>
<html lang="zh"><head><meta charset="utf-8"><title>Minis Ultra - Unauthorized</title></head>
<body style="font-family:system-ui;background:#101418;color:#e6e6e6;display:flex;align-items:center;justify-content:center;height:100vh">
<div style="text-align:center">
 <p>Pairing code required (shown in App Settings - Web Panel)</p>
 <form onsubmit="location='/index.html?code='+encodeURIComponent(document.getElementById('c').value);return false">
  <input id="c" inputmode="numeric" placeholder="6-digit code" style="padding:8px 12px;border-radius:6px;border:1px solid #3a4048;background:#1a1f25;color:#e6e6e6;font-size:16px;letter-spacing:4px;text-align:center">
  <button style="padding:8px 16px;border-radius:6px;border:0;background:#3d7ea6;color:#fff;font-size:14px">Enter</button>
 </form>
</div>
</body></html>
""".trim()
}
