package com.openminis.app.sandbox.offload

import com.openminis.app.logging.AppLogger
import com.openminis.app.offload.OffloadPermissionManager
import com.openminis.app.offload.ShizukuManager
import com.openminis.app.sandbox.BoundedOutputBuffer
import com.openminis.app.sandbox.SpawnSignalMask
import com.openminis.app.sandbox.NativeOffloadHandler
import com.openminis.app.sandbox.NativeOffloadRequest
import com.openminis.app.sandbox.NativeOffloadResult
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Host Magisk / KernelSU `su` passthrough, with Shizuku as fallback.
 *
 * Guest `su` / `android-su` is intercepted by native_offload and executed
 * as the **host** superuser binary (`su -c …`) first. If that binary is
 * missing or Magisk/KernelSU refuses elevation, the same command is retried
 * via Shizuku (`sh -c`) when the binder is ready. Shizuku's own agent
 * permission is not required — `su_cli` is the gate; Shizuku is only the
 * elevation transport. `status` / help / version skip the permission gate.
 *
 * ## [GH#539] 注入缝
 *
 * 四条构造参数把“权限注册 / Agent gate / su 探测 / Shizuku 状态”从真实
 * Android 单例上解耦，默认值就是生产行为，`AppGraph` 仍用无参构造。它们存在
 * 的唯一理由是 deny 分支能在 JVM 单测里被钉住：该分支的错误体
 * `{"ok":false,"error":{"code":"PERMISSION_DENIED",…}}` 与 exit 126 是 Agent
 * 读到的契约，靠设备/root 才能覆盖等于没有回归保护。
 */
class SuOffloadHandler(
    /** [GH#539] 本 build 是否注册了 `su_cli`；未注册必须 fail closed。 */
    private val isRegistered: (String) -> Boolean = { OffloadPermissionManager.isRegistered(it) },
    /** [GH#539] Agent 三态 gate；false = 拒绝。 */
    private val permissionGate: (String, String, NativeOffloadRequest) -> Boolean =
        { toolName, displayName, request -> OffloadGate.allow(toolName, displayName, request) },
    /** [GH#539] 宿主 su 二进制探测（默认真机路径）。 */
    private val findSu: () -> String? = { SuCommand.findSuBinary() },
    /** [GH#539] Shizuku binder 状态（默认真实单例）。 */
    private val currentShizukuState: () -> ShizukuManager.State = { ShizukuManager.snapshot.value.state },
) : NativeOffloadHandler {

    override fun handle(request: NativeOffloadRequest): NativeOffloadResult {
        val parsed = SuCommand.parse(request.argv)
        return when (parsed.kind) {
            SuCommand.Kind.HELP -> NativeOffloadResult(0, HELP)
            SuCommand.Kind.VERSION -> NativeOffloadResult(0, "android-su 1.1 (host Magisk/KernelSU, Shizuku fallback)\n")
            SuCommand.Kind.STATUS -> status()
            SuCommand.Kind.INVALID -> NativeOffloadResult(2, "android-su: missing command. Try `su -c id` or `android-su --help`.\n")
            SuCommand.Kind.EXEC -> {
                // [GH#539] 与 a11y / shizuku handler 对齐：
                //  1) 先查权限注册表 —— checkPermission() 对未知工具默认 BYPASS，
                //     不先查会让“本 build 没注册 su_cli”静默放行；
                //  2) 拒绝文案走 OffloadDenial.permissionDenied 的三态文案，
                //     明确指出是系统层（宿主 su / Shizuku）还是 Agent 权限层拒绝。
                val registered = isRegistered("su_cli")
                if (!registered || !permissionGate("su_cli", "android-su", request)) {
                    val suFound = findSu() != null
                    val shizukuState = currentShizukuState()
                    val layer = when {
                        suFound || shizukuState == ShizukuManager.State.READY ->
                            OffloadDenial.SystemLayer.RUNNING
                        shizukuState == ShizukuManager.State.NEED_PERMISSION ->
                            OffloadDenial.SystemLayer.NOT_AUTHORIZED
                        shizukuState == ShizukuManager.State.NOT_INSTALLED ->
                            OffloadDenial.SystemLayer.NOT_INSTALLED
                        else -> OffloadDenial.SystemLayer.NOT_RUNNING
                    }
                    val message = OffloadDenial.permissionDenied(
                        toolName = "su_cli",
                        displayName = "android-su",
                        systemName = "The host superuser backend (Magisk/KernelSU su, Shizuku fallback)",
                        systemState = layer,
                        systemFix = "Install Magisk/KernelSU, or start and authorize Shizuku via adb or root.",
                        settingsPath = "Settings → Permissions → Host su",
                    )
                    AppLogger.warning(TAG, "PERMISSION_DENIED: $message")
                    val body = JSONObject()
                        .put("ok", false)
                        .put(
                            "error",
                            JSONObject()
                                .put("code", "PERMISSION_DENIED")
                                .put("message", message),
                        )
                        .toString()
                    return NativeOffloadResult(126, body + "\n")
                }
                exec(parsed.command!!, parsed.timeoutMs, request)
            }
        }
    }

    private fun status(): NativeOffloadResult {
        val path = findSu()
        // Same value ShizukuManager.isReady() reads, taken through the seam so
        // the status envelope is testable without a live binder.
        val state = currentShizukuState()
        val shizukuReady = state == ShizukuManager.State.READY
        val shizukuState = state.name
        val preferred = when {
            path != null -> "host-su"
            shizukuReady -> "shizuku"
            else -> "none"
        }
        val data = JSONObject()
            .put("found", path != null)
            .put("path", path ?: JSONObject.NULL)
            .put("backend", preferred)
            .put("preferred", "host-su")
            .put("fallback", "shizuku")
            .put(
                "host_su",
                JSONObject()
                    .put("found", path != null)
                    .put("path", path ?: JSONObject.NULL),
            )
            .put(
                "shizuku",
                JSONObject()
                    .put("ready", shizukuReady)
                    .put("state", shizukuState),
            )
        if (preferred == "none") {
            data.put(
                "message",
                "No host su binary and Shizuku is not ready. Install Magisk/KernelSU, or authorize Shizuku.",
            )
            return NativeOffloadResult(1, data.toString(2) + "\n")
        }
        return NativeOffloadResult(0, data.toString(2) + "\n")
    }

    private fun exec(command: String, timeoutMs: Long, request: NativeOffloadRequest): NativeOffloadResult {
        // Host `su` runs on the phone itself, not in the rebuildable sandbox, so
        // a root deletion here means the device. This arm deliberately ignores
        // YOYO: allowRootDeletion stays false, unlike the guest executor.
        hostRefusal(command)?.let {
            return NativeOffloadResult(126, it + "\n")
        }
        val armed = timeoutMs.coerceIn(1_000L, HOST_SU_MAX_TIMEOUT_MS)
        val su = findSu()
        if (su != null) {
            try {
                val (code, output) = SuCommand.runHost(listOf(su, "-c", command), armed, request.sessionId)
                if (!SuCommand.looksLikeElevationFailure(code, output)) {
                    return NativeOffloadResult(code, output)
                }
                AppLogger.info(TAG, "host su refused elevation (code=$code); trying Shizuku")
                return execViaShizuku(command, armed, "host su refused elevation")
            } catch (t: Throwable) {
                AppLogger.warning(TAG, "su -c failed: ${t.message}")
                return execViaShizuku(command, armed, t.message ?: "host su failed")
            }
        }
        return execViaShizuku(command, armed, "host su binary not found")
    }

    private fun execViaShizuku(
        command: String,
        timeoutMs: Long,
        hostReason: String,
    ): NativeOffloadResult {
        if (!ShizukuManager.isReady()) {
            val state = ShizukuManager.snapshot.value.state.name
            return NativeOffloadResult(
                1,
                "android-su: $hostReason. Shizuku fallback unavailable (state=$state). " +
                    "Install Magisk/KernelSU, or authorize Shizuku in Settings → Permissions.\n",
            )
        }
        val r = ShizukuManager.runProcess(arrayOf("sh", "-c", command), timeoutMs = timeoutMs)
        val body = r.combined.let { if (it.endsWith("\n") || it.isEmpty()) it else it + "\n" }
        return NativeOffloadResult(r.exitCode, body)
    }

    // -- Ultra port: inlined safety rails (fork had them in
    //    GuestWorkloadPolicy / sandbox.kernel, which are not ported) --------


    /**
     * Hard refusals for the host-su lane: block-device writes / formatting and
     * root deletion are irreversible on the phone itself. Mirrors fork's
     * GuestWorkloadPolicy.hostRefusal (blockDeviceRefusal + rootDeletionRefusal,
     * allowRootDeletion always false here).
     */
    private fun hostRefusal(command: String): String? {
        val c = command.lowercase().replace(Regex("\\s+"), " ")
        val formatsDevice = com.openminis.app.security.riskUnits(command).any { unit ->
            val head = com.openminis.app.security.tokenizeCommand(unit)
                .firstOrNull()
                ?.substringAfterLast('/')
            head == "mkfs" || (head != null && head.startsWith("mkfs."))
        }
        val writesDeviceNode = Regex("""\d?>>?\s*/dev/(?:block|mmc|sd[a-z]|nvme|disk|mapper)""")
            .containsMatchIn(c)
        if (formatsDevice || c.contains("of=/dev/") || writesDeviceNode) {
            return "命令未启动（exit 126）：禁止在宿主上操作块设备。"
        }
        if (com.openminis.app.security.rmTargetsRoot(command)) {
            return "命令未启动（exit 126）：禁止删除根目录。"
        }
        return null
    }

    companion object {
        private const val TAG = "SuOffload"
        private const val HELP = """android-su — privileged host command (Magisk/KernelSU, then Shizuku)

This is NOT the guest fake-root inside PRoot. Prefers the device's real
`su` binary (`su -c <command>`). If that binary is missing or Magisk
denies elevation, retries the same command via Shizuku when it is ready.

Usage:
  su -c <command>                 privileged host command
  android-su -c <command>         same
  android-su exec <command>       same (joins remaining argv)
  android-su status               host su + Shizuku readiness (no Magisk prompt)
  android-su --help

Options:
  --timeout <seconds>             kill the host process after N seconds (default 60)

Examples:
  su -c id
  su -c 'ls /data'
  android-su exec getprop ro.build.version.release
"""
    }
}

/** Pure command parser + host su locator, unit-tested without a device. */
internal object SuCommand {
    enum class Kind { HELP, VERSION, STATUS, EXEC, INVALID }

    data class Parsed(
        val kind: Kind,
        val command: String? = null,
        val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    )

    const val DEFAULT_TIMEOUT_MS = 60_000L

    /**
     * [T-su-exec-quoting] `exec` re-joins its remaining argv tokens into one
     * command string that is then handed to `su -c`. The guest shell already
     * stripped the user's quotes, so a token like `/data/x a.txt` arrives as ONE
     * argv slot; a bare `joinToString(" ")` re-split it on the space into two
     * wrong paths on a PRIVILEGED host command. Quote each token when it needs
     * it — POSIX single-quote escaping — so the host re-tokenises exactly the
     * way the guest did. Safe words (no metacharacters) stay unquoted for
     * readability and to match the documented `exec getprop <key>` shape.
     */
    private val SHELL_SAFE_TOKEN = Regex("""[A-Za-z0-9_@%+=:,./-]+""")

    internal fun quoteArg(token: String): String =
        if (token.isNotEmpty() && SHELL_SAFE_TOKEN.matches(token)) token
        else "'" + token.replace("'", "'\\''") + "'"

    // Only binaries that actually implement the `su [-c CMD]` interface. The
    // Magisk / KernelSU manager binaries (magisk, ksu, ksud) are NOT su: calling
    // them as `magisk -c id` prints their version / usage and never elevates, and
    // the odd output would not even trigger the Shizuku fallback. Both projects
    // install a real `su` wrapper at /system/bin/su (overlay) when rooted.
    val SU_CANDIDATES: List<String> = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/su/bin/su",
        "/debug_ramdisk/su",
        "/data/adb/ksu/bin/su",
    )

    fun parse(argv: List<String>): Parsed {
        val args = argv.drop(1)
        if (args.isEmpty()) return Parsed(Kind.HELP)
        var timeoutMs = DEFAULT_TIMEOUT_MS
        var i = 0
        while (i < args.size) {
            when (val a = args[i]) {
                "-h", "--help", "help" -> return Parsed(Kind.HELP, timeoutMs = timeoutMs)
                "--version", "version" -> return Parsed(Kind.VERSION, timeoutMs = timeoutMs)
                "status", "ping" -> return Parsed(Kind.STATUS, timeoutMs = timeoutMs)
                "--timeout" -> {
                    val secs = args.getOrNull(i + 1)?.toLongOrNull()
                    if (secs != null && secs > 0) {
                        timeoutMs = (secs * 1000L).coerceIn(1_000L, HOST_SU_MAX_TIMEOUT_MS)
                    }
                    i += 2
                    continue
                }
                "-c", "--command" -> {
                    // One token = an already-composed shell command line (our own
                    // callers pass that): keep it verbatim. Several tokens = the
                    // user's argv (`android-su -c echo hi`): quote and join them
                    // all instead of silently dropping everything after the first.
                    val rest = args.drop(i + 1)
                    val cmd = when {
                        rest.isEmpty() -> ""
                        rest.size == 1 -> rest[0]
                        else -> rest.joinToString(" ") { quoteArg(it) }
                    }.trim()
                    return if (cmd.isEmpty()) Parsed(Kind.INVALID, timeoutMs = timeoutMs)
                    else Parsed(Kind.EXEC, command = cmd, timeoutMs = timeoutMs)
                }
                "exec" -> {
                    val cmd = args.drop(i + 1).joinToString(" ") { quoteArg(it) }.trim()
                    return if (cmd.isEmpty()) Parsed(Kind.INVALID, timeoutMs = timeoutMs)
                    else Parsed(Kind.EXEC, command = cmd, timeoutMs = timeoutMs)
                }
                else -> {
                    // [PAR-261101-11] Unknown options are refused, never ignored.
                    if (a.startsWith("-")) return Parsed(Kind.INVALID, timeoutMs = timeoutMs)
                    val cmd = args.drop(i).joinToString(" ") { quoteArg(it) }.trim()
                    return if (cmd.isEmpty()) Parsed(Kind.INVALID, timeoutMs = timeoutMs)
                    else Parsed(Kind.EXEC, command = cmd, timeoutMs = timeoutMs)
                }
            }
        }
        return Parsed(Kind.INVALID, timeoutMs = timeoutMs)
    }

    fun findSuBinary(): String? {
        for (path in SU_CANDIDATES) {
            val f = File(path)
            if (f.exists() && f.canExecute()) return path
        }
        for (which in listOf("su")) {
            try {
                val proc = SpawnSignalMask.start(ProcessBuilder("/system/bin/sh", "-c", "command -v $which"))
                val out = proc.inputStream.bufferedReader().readText().trim()
                if (!proc.waitFor(3, TimeUnit.SECONDS)) {
                    proc.destroyForcibly()
                    continue
                }
                out.takeIf { it.isNotEmpty() && File(it).canExecute() }?.let { return it }
            } catch (_: Throwable) {
            }
        }
        return null
    }

    fun runHost(argv: List<String>, timeoutMs: Long, sessionId: String? = null): Pair<Int, String> {
        val pb = ProcessBuilder(argv)
        pb.redirectErrorStream(true)
        val proc = SpawnSignalMask.start(pb)
        val buf = BoundedOutputBuffer(headChars = 32 * 1024, tailChars = 32 * 1024)
        val reader = Thread {
            try {
                proc.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    val chunk = CharArray(4096)
                    while (true) {
                        val n = reader.read(chunk)
                        if (n < 0) break
                        buf.append(chunk, 0, n)
                    }
                }
            } catch (_: Throwable) {
            }
        }
        reader.isDaemon = true
        reader.start()
        val finished = proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        if (!finished) {
            proc.destroyForcibly()
            reader.join(1_000)
            return 124 to "android-su: timed out after ${timeoutMs}ms; process killed\n${buf}"
        }
        reader.join(1_000)
        return proc.exitValue() to buf.toString()
    }

    /**
     * True when the host `su` wrapper itself refused elevation — not when the
     * inner command ran as root and then failed. Timeouts are not elevation
     * failures (the command was already running).
     */
    fun looksLikeElevationFailure(exitCode: Int, output: String): Boolean {
        if (exitCode == 0 || exitCode == 124) return false
        val t = output.trim()
        // Wrapper denials are short. A real command that ran as root can also
        // print "Permission denied"; don't retry those via Shizuku (would
        // execute the payload twice).
        if (t.length > 200) return false
        if (t.lineSequence().count { it.isNotBlank() } > 2) return false
        if (exitCode == 255) return true
        if (exitCode == 1 && t.isEmpty()) return true
        val low = t.lowercase()
        if (low == "permission denied" || low == "access denied") return true
        val deny = listOf(
            "not allowed to su",
            "can't get permission",
            "cannot get permission",
            "authentication failed",
            "no su program",
            "not rooted",
        )
        if (deny.any { low.contains(it) }) return true
        return low.startsWith("su:")
    }
}

/** Host `su` wall-clock ceiling: fork GuestWorkloadPolicy constant, top-level so SuCommand.parse can see it. */
internal const val HOST_SU_MAX_TIMEOUT_MS: Long = 120_000L
