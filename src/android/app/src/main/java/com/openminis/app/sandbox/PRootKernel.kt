package com.openminis.app.sandbox

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.util.Log
import kotlinx.coroutines.sync.withLock
import com.openminis.app.data.FileMentionIndex
import com.openminis.app.di.AppGraph
import java.io.File
import java.util.TimeZone
import java.util.concurrent.ConcurrentNavigableMap
import java.util.concurrent.ConcurrentSkipListMap
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * PRoot configuration holder and command builder.
 * Corresponds to iOS ISHKernel — but since PRoot is process-per-command
 * (not a persistent kernel), this object holds configuration state
 * and builds proot command lines.
 */
object PRootKernel {

    private const val TAG = "PRootKernel"

    // @Volatile: the fast-path `if (isBooted) return` in boot() and the
    // ExecutionCoordinator auto-boot check run on arbitrary threads; without
    // volatile a caller could re-run the whole boot body (double install,
    // double NativeOffloadServer.start) after another caller had finished it.
    @Volatile
    var isBooted: Boolean = false
        private set

    /**
     * Serializes the boot body. Two concurrent first-boot entries exist —
     * ExecutionCoordinator's auto-boot inside its session mutex, and
     * TerminalSession.start() — both can hit boot() before either finished.
     * A Mutex (not `synchronized`) because the guarded region contains
     * suspension points: a monitor held across a suspend leaks the lock when
     * the coroutine resumes on another thread. Mirrors the double-checked
     * pattern of RootfsManager.getInstance.
     */
    private val bootMutex = Mutex()

    /** Path to native library directory (for LD_LIBRARY_PATH). */
    var nativeLibDir: String = ""
        private set

    /** Path to PRoot loader binary (64-bit). */
    var prootLoaderPath: String = ""
        private set

    /** Path to PRoot loader binary (32-bit). */
    var prootLoader32Path: String = ""
        private set

    private var rootfsManagerRef: RootfsManager? = null
    private val rootfsManager: RootfsManager get() = checkNotNull(rootfsManagerRef) { "PRootKernel.boot must be called first" }

    /**
     * [T-android-env-first-turn] Guards [boot]. See the comment there: the
     * `isBooted` flag alone is a check-then-act race because it flips only
     * after the slow install work has finished.
     */
    private val bootMutex = kotlinx.coroutines.sync.Mutex()

    /** Custom environment variables injected into every proot command. */
    val customEnvironment: MutableMap<String, String> = mutableMapOf()

    /**
     * Bind mounts: Linux path -> host filesystem path.
     *
     * ConcurrentSkipListMap, not LinkedHashMap: writers (addBindMount /
     * applyMountedFoldersSnapshot / syncSharedStorageBindMounts, from boot and
     * mounted-folder CRUD) raced readers (buildProotCommand, resolveHostPath,
     * TerminalSession.buildTermuxArgs) with no lock — a resize during iteration
     * could throw CME or observe torn state. Iteration order changes from
     * insertion order to lexicographic, which is safe everywhere it is
     * consumed: the map never holds nested guest prefixes (no key is a path
     * prefix of another key), so proot's `-b host:linux` list is
     * order-independent, and resolveHostPath does its own longest-prefix
     * ordering via descendingMap().
     */
    val bindMounts: ConcurrentNavigableMap<String, String> = ConcurrentSkipListMap()

    /**
     * [T-android-session-private-mounts] LEGACY fallback for readers that
     * resolve a per-session `/var/minis/...` path with no session id through
     * [resolveHostPath]. It reproduces exactly what they got before (the
     * session that most recently built a shell), but as an explicit, logged
     * hint instead of a side effect on the mount table. Session-aware callers
     * use [resolveSessionHostPath] and never read it.
     */
    @Volatile
    private var legacySessionId: String? = null

    @Volatile
    private var legacyFilesDir: File? = null

    fun noteLegacySession(context: Context, sessionId: String) = noteLegacySession(context.filesDir, sessionId)

    internal fun noteLegacySession(filesDir: File, sessionId: String) {
        legacyFilesDir = filesDir
        legacySessionId = sessionId
    }

    /** How many times the legacy fallback answered (diagnostics / tests). */
    @Volatile
    var legacyResolveCount: Long = 0
        private set


    /**
     * Initialize the PRoot environment: install rootfs and proot binary.
     */
    suspend fun boot(context: Context) {
        if (isBooted) {
            Log.d(TAG, "Already booted")
            return
        }
        // [T-android-env-first-turn] Serialize boot. `isBooted` is only set at
        // the END of this function, so a bare check-then-act let a second
        // caller walk straight past it while the first was still suspended
        // inside installIfNeeded(). Both then raced on, and whoever spawned a
        // shell first did it with nativeLibDir/prootLoaderPath still empty —
        // proot then bare-execve'd the rootfs busybox and SELinux killed it
        // with `execve("/bin/sh"): Permission denied`.
        bootMutex.withLock {
            // Re-check under the lock: the caller we queued behind may have
            // completed the boot while we waited.
            if (isBooted) {
                Log.d(TAG, "Already booted (post-lock)")
                return@withLock
            }
            bootLocked(context)
        }
    }

    /**
     * The blocking boot body, serialized by [boot] and forced onto IO.
     * [T-android-startup-splash-hang] The dispatcher switch used to be
     * missing, so the first terminal open (or auto-boot) ran the whole
     * install on the caller's thread.
     */
    private suspend fun bootLocked(context: Context) {
        if (isBooted) {
            Log.d(TAG, "Already booted (double-checked)")
            return
        }
        withContext(Dispatchers.IO) {
        rootfsManagerRef = RootfsManager.getInstance(context)
        rootfsManager.installIfNeeded()
        rootfsManager.installProotIfNeeded()

        // Overlay assets/default_mount/ onto the rootfs so updated profile
        // scripts and URL-interception wrappers ship with each app update
        // (version-stamped inside applyDefaultMountOverlay — repeat boots of
        // the same build skip the copy). Mirrors iOS
        // RootfsManager.applyDefaultMountOverlay.
        rootfsManager.applyDefaultMountOverlay()
        rootfsManager.applyHostTimezone()

        // Re-apply user mirror selections — the overlay above ships stock
        // config files (pip.conf, .npmrc, repositories) and would otherwise
        // revert user-chosen mirrors on every boot. Mirrors iOS ordering in
        // ISHTerminalView.startShell().
        com.openminis.app.ui.sandbox.MirrorSpeedTestViewModel.applyAllActiveMirrors(context)
        com.openminis.app.ui.sandbox.MirrorSpeedTestViewModel.autoDetectOnceIfNeeded(context)

        // Off the critical boot path: heal mirrors first so a dead apt
        // source cannot burn dpkg/pip retry strikes, then retry failed
        // restores, then snapshot. One IO job so these never interleave
        // (they also serialize on RootfsManager.aptMutex).
        (context.applicationContext as? com.openminis.app.MinisApp)
            ?.appCoroutineScopes?.io?.launch {
            runCatching { rootfsManager.runMinisMirrorAuto() }
                .onFailure { Log.e(TAG, "[boot] mirror auto failed", it) }
            runCatching { rootfsManager.seedNetworkTools() }
                .onFailure { Log.e(TAG, "[boot] seed network tools failed", it) }
            runCatching { rootfsManager.retryFailedDpkgWorld() }
                .onFailure { Log.e(TAG, "[boot] retry dpkg world failed", it) }
            runCatching { rootfsManager.retryFailedPipWorld() }
                .onFailure { Log.e(TAG, "[boot] retry pip world failed", it) }
            runCatching { rootfsManager.dumpDpkgWorld() }
                .onFailure { Log.e(TAG, "[boot] dump dpkg world failed", it) }
            runCatching { rootfsManager.dumpPipWorld() }
                .onFailure { Log.e(TAG, "[boot] dump pip world failed", it) }
        }

        // Refresh DNS from system (mirrors iOS ISHKernel.configureDns)
        rootfsManager.refreshDns()

        // LD_LIBRARY_PATH for the extracted native libs. talloc used to be
        // staged here under a versioned name; deps/build_proot.sh now links it
        // statically, so only the native lib dir is needed.
        nativeLibDir = rootfsManager.nativeLibDir.absolutePath

        // PROOT_LOADER / PROOT_LOADER_32 overrides. The loader is bundled into
        // the proot binary (extracted via /proc/self/fd at runtime), so these
        // files normally do not exist — kept only to honour a side-loaded
        // loader if one is present.
        val loaderPath = File(rootfsManager.nativeLibDir, "libproot-loader.so")
        val loader32Path = File(rootfsManager.nativeLibDir, "libproot-loader32.so")
        if (loaderPath.exists()) prootLoaderPath = loaderPath.absolutePath
        if (loader32Path.exists()) prootLoader32Path = loader32Path.absolutePath

        // Set default PATH for Ubuntu Linux
        customEnvironment.putIfAbsent(
            "PATH",
            "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:/opt/bin:" +
                "/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/platform-tools:" +
                "/opt/android-sdk/build-tools/35.0.2:/opt/android-sdk/cmake/3.22.1/bin:/opt/gradle/bin",
        )
        customEnvironment.putIfAbsent("DEBIAN_FRONTEND", "noninteractive")
        // pip/python block-buffer on a pipe. Without this, a package install
        // prints nothing until the process exits.
        customEnvironment.putIfAbsent("PYTHONUNBUFFERED", "1")
        customEnvironment.putIfAbsent("SHELL", "/bin/bash")
        customEnvironment.putIfAbsent("ANDROID_HOME", "/opt/android-sdk")
        customEnvironment.putIfAbsent("ANDROID_SDK_ROOT", "/opt/android-sdk")
        customEnvironment.putIfAbsent("HOME", "/root")

        // URL interception: seed $BROWSER directly into every process envp
        // so non-login shells (which never source /etc/profile.d/minis.sh)
        // still route webbrowser.open()/etc into the host OpenOffloadHandler.
        // Mirrors iOS ISHShellExecutor.m:333.
        customEnvironment["BROWSER"] = "/usr/local/bin/minis-open"   // T195: force override; user dotfile BROWSER= would otherwise win

        // ash-specific: ENV points at a file the shell sources on startup.
        // Our /etc/profile sources /etc/profile.d/*.sh, so non-login shells
        // (PersistentShell uses plain `/bin/sh`) still pick up HISTFILE,
        // aliases, and the rest of the shipped profile. Mirrors iOS
        // ISHShellExecutor.m:326.
        customEnvironment.putIfAbsent("ENV", "/etc/profile")

        // Character-set declaration for tools that probe $CHARSET instead of
        // $LANG (e.g. some ncurses builds, older Python scripts). iOS sets
        // this in ISHShellExecutor.m:325.
        customEnvironment.putIfAbsent("CHARSET", "UTF-8")

        // [T-android-guest-utf8-locale] Under the POSIX default locale,
        // locale-dependent output (ncurses, coreutils, Python) mangles
        // non-ASCII; only the interactive terminal ever set a LANG. C.UTF-8
        // is always present in the rootfs; a user/exported LANG wins via
        // putIfAbsent.
        customEnvironment.putIfAbsent("LANG", "C.UTF-8")

        // Tool-compat env — match iOS ISHShellExecutor.m:358-360 so identical
        // scripts produce identical output. NO_COLOR: suppress ANSI color
        // (informal standard). PYTHONDONTWRITEBYTECODE: no .pyc litter.
        // GOMAXPROCS=2: keep Go runtimes modest, as iOS does.
        customEnvironment.putIfAbsent("NO_COLOR", "1")
        customEnvironment.putIfAbsent("PYTHONDONTWRITEBYTECODE", "1")
        customEnvironment.putIfAbsent("GOMAXPROCS", "2")

        // [T-android-git-safe-directory / port-upstream-1.16 gitconfig preset]
        // The workspace is bind-mounted from the app's data dir; inside proot
        // the uid does not match the owner git recorded, so every git command
        // died with "detected dubious ownership". Preset through the documented
        // GIT_CONFIG_* env channel (no file writes); a user-supplied
        // GIT_CONFIG_COUNT wins via putIfAbsent.
        customEnvironment.putIfAbsent("GIT_CONFIG_COUNT", "2")
        customEnvironment.putIfAbsent("GIT_CONFIG_KEY_0", "safe.directory")
        customEnvironment.putIfAbsent("GIT_CONFIG_VALUE_0", "*")
        customEnvironment.putIfAbsent("GIT_CONFIG_KEY_1", "core.createObject")
        customEnvironment.putIfAbsent("GIT_CONFIG_VALUE_1", "rename")

        // T222: PRoot's link2symlink extension creates .l2s.* sentinel files
        // alongside every hardlinked file. uv's default `hardlink` mode tries
        // to re-link these sentinels when populating site-packages from cache,
        // and PRoot rejects the second link with EPERM. Force uv to symlink
        // package files instead so the sentinels are never used as link
        // sources. Reported as openminis/openminis#7.
        // Mirrored in default_mount/etc/profile.d/minis.sh for login shells.
        customEnvironment.putIfAbsent("UV_LINK_MODE", "symlink")

        // [T-git-createobject-rename] openminis/openminis#375 / #409: Git's
        // default core.createObject=link makes gc / repack / commit call
        // link(), which link2symlink turns into .l2s.* sentinels inside
        // .git/objects (undeletable once Git chmods the pack dir 0555).
        // `rename` keeps Git off link() entirely. The old `copy` written by
        // minis.sh is not a valid value and made every git command fatal.
        // Injected as environment config so non-login shells get it too, and
        // only when nothing has claimed GIT_CONFIG_COUNT already, so a
        // user-supplied GIT_CONFIG_* set is never clobbered.
        if (!customEnvironment.containsKey("GIT_CONFIG_COUNT")) {
            customEnvironment.putIfAbsent("GIT_CONFIG_COUNT", "1")
            customEnvironment.putIfAbsent("GIT_CONFIG_KEY_0", "core.createObject")
            customEnvironment.putIfAbsent("GIT_CONFIG_VALUE_0", "rename")
        }

        // ProcessBuilder inherits Android's TMPDIR (the host cache); PRoot
        // treats it as a *guest* path, and dpkg/apt then fail unpacking. Always
        // pin guest temp to /tmp. Mirrored in default_mount's minis.sh and the
        // setup scripts.
        customEnvironment["TMPDIR"] = "/tmp"
        customEnvironment["TMP"] = "/tmp"
        customEnvironment["TEMP"] = "/tmp"

        // Guest TLS: point every common client at the Android-injected bundle
        // so HTTPS works even when ubuntu-base CA hash-symlinks did not extract.
        customEnvironment["SSL_CERT_FILE"] = "/etc/ssl/certs/ca-certificates.crt"
        customEnvironment["SSL_CERT_DIR"] = "/etc/ssl/certs"
        customEnvironment["CURL_CA_BUNDLE"] = "/etc/ssl/certs/ca-certificates.crt"
        customEnvironment["REQUESTS_CA_BUNDLE"] = "/etc/ssl/certs/ca-certificates.crt"
        customEnvironment["GIT_SSL_CAINFO"] = "/etc/ssl/certs/ca-certificates.crt"
        customEnvironment["PIP_CERT"] = "/etc/ssl/certs/ca-certificates.crt"
        customEnvironment["NODE_EXTRA_CA_CERTS"] = "/etc/ssl/certs/ca-certificates.crt"
        customEnvironment["BASH_ENV"] = "/etc/profile.d/minis-limits.sh"

        // Inject device timezone so Alpine userspace sees local time.
        // Mirrors iOS ISHShellExecutor.m:335-353 — uses POSIX TZ format with a
        // fixed name ("LCL") to avoid abbreviations like "GMT+8" which contain
        // +/- and confuse musl's TZ parser. POSIX sign is reversed from UTC
        // offset (UTC+8 → "LCL-8"), matching iOS exactly.
        customEnvironment["TZ"] = guestTz()

        // Propagate the Android system HTTP proxy into every sandboxed
        // process so curl/wget/pip/npm reuse the user's system or enterprise
        // proxy (and packet-capture tools like Charles / mitmproxy just work).
        // PROXY_CHANGE_ACTION is wired up in MinisApp so live shells pick up
        // proxy toggles without a restart.
        customEnvironment.putAll(systemProxyEnv(context))

        // Register global bind mounts so direct file I/O tools (file_read, file_edit)
        // can resolve /var/minis/{memory,skills,shared}/... (idempotent).
        registerGlobalBindMounts(context)

        // Start the native_offload server so the proot extension can reach it
        // over the abstract unix socket. Handlers must have been registered
        // via NativeOffloadServer.register() before this point.
        NativeOffloadServer.start(rootfsManager.rootfsDir)

        // Materialize stub binaries inside the rootfs for each handler so
        // /bin/sh's PATH search succeeds and triggers an execve the extension
        // can intercept. The stub's content is irrelevant — proot rewrites
        // the execve before it runs.
        installOffloadHandlerStubs(rootfsManager.rootfsDir)

        // [FEAT-261103-02] Bind targets for the global dirs. A fresh rootfs
        // gets them from RootfsManager; one extracted by an older build has
        // no /var/minis/docs, and PRoot drops a bind whose target is missing.
        for (subdir in SessionMounts.GLOBAL_SUBDIRS) {
            File(rootfsManager.rootfsDir, "var/minis/$subdir").mkdirs()
        }

        // T219-6: now that rootfs is on disk, materialize /var/minis/mounts/<name>
        // placeholder dirs that PRoot's `-b` needs as bind targets. The earlier
        // applyMountedFoldersSnapshot in MinisApp.onCreate ran before boot and
        // its mkdirs went nowhere; this re-run covers the mount entries that
        // were known at app launch.
        applyMountedFoldersSnapshot(context)

        isBooted = true
        HostStatusPublisher.start(context, rootfsManager.rootfsDir)
        // [GH#511] Rootfs is ready — fire the user boot hook asynchronously.
        // Never await it here: a slow/hung script must not delay the first
        // shell command or the app UI. See BootHook for the PRoot /proc and
        // flock caveats that script authors need to know.
        BootHook.launch(context, rootfsManager.rootfsDir)
        Log.i(TAG, "PRoot kernel booted " +
            "rootfs=${rootfsManager.rootfsDir.absolutePath} " +
            "nativeLibDir=$nativeLibDir " +
            "loader=$prootLoaderPath " +
            "bindMounts=${bindMounts.size} " +
            "offloadHandlers=${NativeOffloadServer.registeredHandlers.sorted()}")
        }
    }

    fun addBindMount(linuxPath: String, hostPath: String) {
        if (isPerSessionPath(linuxPath)) {
            // Would reintroduce last-writer-wins for every global reader.
            Log.e(TAG, "refusing per-session bind mount in the global table: $linuxPath -> $hostPath")
            return
        }
        bindMounts[linuxPath] = hostPath
    }

    /** True for `/var/minis/<attachments|offloads|workspace|browser>` and below. */
    fun isPerSessionPath(linuxPath: String): Boolean {
        if (!linuxPath.startsWith("/var/minis/")) return false
        val sub = linuxPath.removePrefix("/var/minis/").substringBefore('/')
        return sub in perSessionSubdirs
    }

    /**
     * Register the global (session-independent) Minis bind mounts so direct
     * file I/O tools (file_read, file_edit) can resolve
     * `/var/minis/{skills,shared}/...` without needing PRoot to be
     * booted or any shell to have started. Memory is per-session.
     * Safe to call repeatedly.
     */
    fun registerGlobalBindMounts(context: Context) {
        val globalBase = File(context.filesDir, "minis-global")
        // [T-mcp-integration-android] mcp-servers is global (like memory/skills):
        // binding it here makes the in-PRoot minis-mcp-cli read/write the SAME
        // servers.json the Android Settings UI does (host: minis-global/mcp-servers).
        // [FEAT-261103-02] docs (the Minis manual) rides the same list.
        SessionMounts.GLOBAL_SUBDIRS.forEach { subdir ->
            val hostDir = File(globalBase, subdir).also { it.mkdirs() }
            bindMounts["/var/minis/$subdir"] = hostDir.absolutePath
        }
        // [DOC-261106-05] /var/minis/docs is read-only inside PRoot too.
        MinisManual.configureReadOnly(context.filesDir)
    }

    fun removeBindMount(linuxPath: String) {
        bindMounts.remove(linuxPath)
    }

    fun clearBindMounts() {
        bindMounts.clear()
    }

    // ── User-mounted external folders (T219) ──────────────────────────────
    //
    // Linux prefix every external mount lives under inside the rootfs.
    // PRoot's `-b host:linux` flag is per-invocation, so the diff-sync
    // applied via [applyMountedFoldersSnapshot] only affects subsequent
    // shell_execute calls — live processes won't observe a CRUD mid-flight.
    internal const val MOUNTS_LINUX_PREFIX = "/var/minis/mounts/"

    // Sentinel in the read-only write-guard wrapper scripts so we can recognize
    // and remove our own wrappers (vs a user/busybox binary of the same name).
    private const val GUARD_MARKER = "minis-mount-readonly-guard"

    /**
     * Reconcile [bindMounts] keys under `/var/minis/mounts/` with the
     * current snapshot of the user-mounted folders store in [AppGraph]
     * (installed by MinisApp at launch; nullable — tools and the
     * file-mention index tolerate `null` and treat it as "no mounts").
     * Removes stale entries, adds new ones, updates host paths in place
     * when the user re-points a mount. Idempotent — call from boot +
     * after every CRUD on the store.
     *
     * Mounts whose tree URI doesn't decode to a POSIX path readable by
     * us (cloud-only providers, `Android/data/<otherPkg>` under strict
     * scoped storage, etc.) are skipped silently — surfacing an error
     * is the responsibility of the picker UI in T219-2.
     */
    fun applyMountedFoldersSnapshot(context: Context) {
        val store = mountedFoldersStore
        val desired: Map<String, String> = if (store == null) {
            emptyMap()
        } else {
            store.entries.value
                .mapNotNull { entry ->
                    val host = resolveTreeUriToHostPath(entry.treeUri, context) ?: return@mapNotNull null
                    "$MOUNTS_LINUX_PREFIX${entry.name}" to host
                }
                .toMap()
        }

        // Remove stale /var/minis/mounts/* keys not in desired.
        val stale = bindMounts.keys
            .filter { it.startsWith(MOUNTS_LINUX_PREFIX) }
            .filter { it !in desired }
        for (key in stale) bindMounts.remove(key)

        // Add or update.
        for ((linuxPath, hostPath) in desired) {
            bindMounts[linuxPath] = hostPath
        }

        // T219-6: PRoot's `-b host:linux` requires the linux target to exist
        // inside the rootfs as a real directory; otherwise PRoot silently skips
        // the bind. Materialize a placeholder dir for each /var/minis/mounts/<name>
        // (and clean up stale ones) so the bind actually takes effect.
        materializeMountTargets(context, desired.keys)

        // T219-4: raw shell writes (touch/cp/mv/tee/… and `>` redirects) bypass
        // the FileWriteTool/FileEditTool read-only guard because proot `-b` has no
        // read-only modifier. Install shell wrappers that reject writes whose
        // target lands under an effectively-read-only mount, so the agent gets a
        // clear "read-only mounted folder" error in the shell instead of a write
        // that silently no-ops (Android 10 shadow FUSE) or a confusing raw EACCES.
        val readOnlyLinuxPrefixes = store?.entries?.value.orEmpty()
            .filter { it.name in desired.keys.map { k -> k.removePrefix(MOUNTS_LINUX_PREFIX) } }
            .filterNot { it.effectiveWritable }
            .map { "$MOUNTS_LINUX_PREFIX${it.name}" }
        installMountWriteGuards(context, readOnlyLinuxPrefixes)

        val entryCount = store?.entries?.value?.size ?: 0
        Log.i(
            TAG,
            "applyMountedFoldersSnapshot: entries=$entryCount active=${desired.size} removed=${stale.size} " +
                storageAccessDiag(context),
        )
        if (entryCount > desired.size) {
            Log.w(
                TAG,
                "applyMountedFoldersSnapshot: ${entryCount - desired.size} mount(s) dropped — host path " +
                    "unresolved or unreadable (see resolveTreeUriToHostPath warnings above)",
            )
        }
    }

    /**
     * Bind host shared storage into the guest when All Files Access (or
     * legacy WRITE_EXTERNAL_STORAGE on API 29) is granted. PRoot `-b` then
     * gives POSIX read/write without going back through SAF DocumentFile.
     * Does not override a user mount already named `sdcard`.
     */
    private fun applySharedStorageBinds(context: Context, desired: MutableMap<String, String>) {
        val userNamed = desired.keys.any { it.removePrefix(MOUNTS_LINUX_PREFIX) == "sdcard" }
        val plan = sharedStoragePlan(context, userNamed)
        syncSharedStorageBindMounts(plan, userNamed)
        val mounted = plan[SharedStorageBindPlan.MOUNTS_SDCARD]
        if (mounted != null) desired[SharedStorageBindPlan.MOUNTS_SDCARD] = mounted
        if (plan.isNotEmpty()) materializeSharedStorageTargets(context, plan.keys)
    }

    /**
     * Binds [PersistentShell] must pass on `-b`. [bindMounts] alone is not
     * that argv, so a grant that only updated the kernel map left `/sdcard`
     * as an empty rootfs directory inside `shell_execute`.
     */
    fun shellSharedStorageBinds(context: Context, publish: Boolean = true): Map<String, String> {
        val userNamed = AppGraph.mountedFoldersStoreOrNull()?.entries?.value?.any { it.name == "sdcard" } == true
        val plan = sharedStoragePlan(context, userNamed)
        if (!publish) return plan
        syncSharedStorageBindMounts(plan, userNamed)
        if (plan.isNotEmpty()) materializeSharedStorageTargets(context, plan.keys)
        return plan
    }

    private fun sharedStoragePlan(context: Context, userNamedSdcard: Boolean): Map<String, String> {
        val host = Environment.getExternalStorageDirectory()?.absolutePath
        val granted = !host.isNullOrBlank() &&
            hasSharedStorageAccess(context) &&
            File(host).canRead()
        return SharedStorageBindPlan.plan(if (granted) host else null, userNamedSdcard)
    }

    private fun syncSharedStorageBindMounts(plan: Map<String, String>, userNamedSdcard: Boolean) {
        for (linux in listOf(SharedStorageBindPlan.SDCARD, SharedStorageBindPlan.EMULATED)) {
            val host = plan[linux]
            if (host == null) bindMounts.remove(linux) else bindMounts[linux] = host
        }
        val mounted = SharedStorageBindPlan.MOUNTS_SDCARD
        if (mounted in plan) bindMounts[mounted] = plan.getValue(mounted)
        else if (!userNamedSdcard) bindMounts.remove(mounted)
    }

    private fun materializeSharedStorageTargets(context: Context, linuxPaths: Collection<String>) {
        materializeAbsoluteTargets(
            context,
            linuxPaths.filter { !it.startsWith(MOUNTS_LINUX_PREFIX) },
        )
        val rootfs = try {
            RootfsManager.getInstance(context).rootfsDir
        } catch (t: Throwable) {
            Log.w(TAG, "materializeSharedStorageTargets: rootfs not yet available: ${t.message}")
            return
        }
        for (linux in linuxPaths) {
            if (!linux.startsWith(MOUNTS_LINUX_PREFIX)) continue
            File(rootfs, linux.removePrefix("/")).mkdirs()
        }
    }

    private fun hasSharedStorageAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED ||
                context.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
    }

    private fun materializeAbsoluteTargets(context: Context, linuxPaths: List<String>) {
        val rootfs = try {
            RootfsManager.getInstance(context).rootfsDir
        } catch (t: Throwable) {
            Log.w(TAG, "materializeAbsoluteTargets: rootfs not yet available: ${t.message}")
            return
        }
        for (linuxPath in linuxPaths) {
            File(rootfs, linuxPath.removePrefix("/")).mkdirs()
        }
    }

    /**
     * Ensure each `/var/minis/mounts/<name>` has a real (empty) directory
     * inside the rootfs that PRoot can bind onto. Also removes stale
     * placeholder dirs whose mount entry was unmounted, so old names don't
     * keep appearing in `ls /var/minis/mounts/`.
     */
    private fun materializeMountTargets(context: Context, desiredLinuxPaths: Set<String>) {
        val rootfs = try {
            RootfsManager.getInstance(context).rootfsDir
        } catch (t: Throwable) {
            Log.w(TAG, "materializeMountTargets: rootfs not yet available: ${t.message}")
            return
        }
        val mountsRoot = File(rootfs, "var/minis/mounts").also { it.mkdirs() }

        // Create placeholder dirs for desired names.
        for (linuxPath in desiredLinuxPaths) {
            val name = linuxPath.removePrefix(MOUNTS_LINUX_PREFIX)
            File(mountsRoot, name).also { d ->
                if (!d.exists()) d.mkdirs()
            }
        }

        // Clean placeholder dirs that no longer correspond to a mount.
        val desiredNames = desiredLinuxPaths.map { it.removePrefix(MOUNTS_LINUX_PREFIX) }.toSet()
        mountsRoot.listFiles()?.forEach { f ->
            if (f.isDirectory && f.name !in desiredNames) {
                f.deleteRecursively()
            }
        }
    }

    /**
     * True when [linuxPath] resolves under a `/var/minis/mounts/<name>`
     * mount whose effective writability is false. Used by [FileWriteTool]
     * and [FileEditTool] to short-circuit before touching disk; mirrors
     * iOS `MountedFolderCoordinator.isLinuxPathUnderReadOnlyMount`.
     *
     * The shell can technically still write through a PRoot bind because
     * `-b` has no read-only modifier — that's why the mount-detail screen
     * uses honest "Locked / Unlocked" wording. Defense-in-depth via a
     * shell-level wrapper is tracked as T219-4 follow-up (optional).
     */
    fun isLinuxPathUnderReadOnlyMount(linuxPath: String): Boolean {
        if (!linuxPath.startsWith(MOUNTS_LINUX_PREFIX)) return false
        val store = AppGraph.mountedFoldersStoreOrNull() ?: return false
        val rest = linuxPath.removePrefix(MOUNTS_LINUX_PREFIX)
        val name = rest.substringBefore('/')
        if (name.isEmpty()) return false
        val entry = store.entries.value.firstOrNull { it.name == name } ?: return false
        return !entry.effectiveWritable
    }

    /**
     * Snapshot of mount roots for the @-mention index. Skips entries
     * whose tree URI doesn't resolve to a POSIX path on this device.
     */
    fun mountEntriesForIndex(context: Context): List<FileMentionIndex.MountEntry> {
        val store = AppGraph.mountedFoldersStoreOrNull() ?: return emptyList()
        return store.entries.value.mapNotNull { entry ->
            val host = resolveTreeUriToHostPath(entry.treeUri, context) ?: return@mapNotNull null
            FileMentionIndex.MountEntry(name = entry.name, root = File(host))
        }
    }

    /**
     * Decode a SAF tree URI (the `content://com.android.externalstorage.documents/tree/<volume>:<rel>`
     * form returned by `ACTION_OPEN_DOCUMENT_TREE`) into an absolute POSIX
     * path on the host filesystem so PRoot's `-b` flag can bind it. This
     * is "Option A" from the T219 spec: the dominant Obsidian-vault /
     * Downloads / DCIM use cases all live under `/storage/emulated/0` or
     * a removable volume's mount directory and are openable directly by
     * our app uid.
     *
     * Returns null when:
     *   - the URI is from a non-`externalstorage` provider (Drive,
     *     Dropbox, OneDrive — those have no POSIX path),
     *   - the volume id can't be resolved (rare — likely a removed
     *     SD card),
     *   - the resolved path doesn't exist or isn't readable by us
     *     (e.g. another app's `Android/data/<pkg>` under strict scoped
     *     storage).
     *
     * Workers A's later `MountedFolderCoordinator` will likely hoist
     * this exact algorithm into the data layer with a `resolvedHostPath`
     * cache field on `MountedFoldersStore.Entry`. Kept inline here so
     * T219-3 can ship before A finishes.
     */
    private fun resolveTreeUriToHostPath(treeUriString: String, context: Context): String? = try {
        val treeUri = Uri.parse(treeUriString)
        if (treeUri.authority != "com.android.externalstorage.documents") {
            null
        } else {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val parts = docId.split(':', limit = 2)
            val volumeId = parts.getOrNull(0).orEmpty()
            val relPath = parts.getOrNull(1).orEmpty()
            val volumeRoot = resolveVolumeRoot(volumeId, context)
            if (volumeRoot == null) {
                Log.w(TAG, "resolveTreeUriToHostPath: unknown volume '$volumeId' for $treeUriString")
                null
            } else {
                val candidate = if (relPath.isEmpty()) File(volumeRoot) else File(volumeRoot, relPath)
                // Diagnose the common "mounted folder reads empty" failure: the
                // resolved host dir exists but the app process (raw POSIX, via
                // proot) can't readdir it because the ROM only grants the
                // /mnt/runtime/default FUSE view. list() returning null == EACCES.
                if (candidate.exists() && candidate.canRead()) {
                    val childCount = candidate.list()?.size
                    if (childCount == null) {
                        Log.w(
                            TAG,
                            "resolveTreeUriToHostPath: host=${candidate.absolutePath} canRead=true " +
                                "but list() returned null (readdir EACCES / scoped-storage filtered) — " +
                                "mount will appear empty. ${storageAccessDiag(context)}",
                        )
                    } else {
                        Log.i(
                            TAG,
                            "resolveTreeUriToHostPath: host=${candidate.absolutePath} readable childCount=$childCount",
                        )
                    }
                    candidate.absolutePath
                } else {
                    Log.w(
                        TAG,
                        "resolveTreeUriToHostPath: host=${candidate.absolutePath} " +
                            "exists=${candidate.exists()} canRead=${candidate.canRead()} — bind skipped",
                    )
                    null
                }
            }
        }
    } catch (t: Throwable) {
        Log.w(TAG, "resolveTreeUriToHostPath failed for $treeUriString: ${t.message}")
        null
    }

    /**
     * One-line summary of the app's effective external-storage access, for the
     * mount log trail. Explains *why* a resolved host dir might readdir empty:
     * on Android 11+ it's MANAGE_EXTERNAL_STORAGE; on Android 10 base ROMs
     * (HarmonyOS/EMUI) it's whether legacy READ_EXTERNAL_STORAGE was granted.
     */
    private fun storageAccessDiag(context: Context): String {
        val sdk = Build.VERSION.SDK_INT
        return when {
            sdk >= Build.VERSION_CODES.R ->
                "sdk=$sdk allFilesAccess=${Environment.isExternalStorageManager()}"
            else -> {
                val granted = context.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                // Issue #118: isExternalStorageLegacy() is API 29; on our
                // minSdk 26..28 floor the unguarded call was a hard
                // NoSuchMethodError on the boot path (a ~250ms crash loop).
                // Below 29 storage is unconditionally legacy.
                val legacyOptIn = if (sdk >= Build.VERSION_CODES.Q) {
                    Environment.isExternalStorageLegacy().toString()
                } else {
                    "n/a(pre-Q)"
                }
                "sdk=$sdk legacyStorageGranted=$granted legacyExtStorageOptIn=$legacyOptIn"
            }
        }
    }

    private fun resolveVolumeRoot(volumeId: String, context: Context): String? {
        if (volumeId.equals("primary", ignoreCase = true) || volumeId.isEmpty()) {
            return Environment.getExternalStorageDirectory()?.absolutePath
        }
        // getStorageVolumes() is API 24; with minSdk 26 the old `>= N` gate was
        // always true, so it is unwrapped. `volume.directory` is API 30 (R) —
        // that gate stays, it is real.
        val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager ?: return null
        for (volume in sm.storageVolumes) {
            if (volume.uuid?.equals(volumeId, ignoreCase = true) == true) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    return volume.directory?.absolutePath
                }
            }
        }
        return null
    }

    /**
     * Build a POSIX TZ string from the current system timezone.
     *
     * Matches iOS ISHShellExecutor.m:335-353 byte-for-byte:
     *   UTC+8:00 → "LCL-8"
     *   UTC+5:30 → "LCL-5:30"
     *   UTC-3:00 → "LCL+3"
     *
     * POSIX TZ sign is inverted relative to UTC offset, and we use the fixed
     * name "LCL" to avoid musl's confused parsing of abbreviations like
     * "GMT+8" (which contain an embedded sign).
     */
    /**
     * Zone id when the phone has one (`Asia/Shanghai`). POSIX `LCL-8` makes
     * `date +%Z` print LCL even after `/etc/localtime` is correct.
     */
    fun guestTz(): String {
        val id = TimeZone.getDefault().id
        return if (id.contains('/') && !id.startsWith("GMT")) id else posixTz()
    }

    fun posixTz(): String {
        val offsetMs = TimeZone.getDefault().getOffset(System.currentTimeMillis())
        val secs = offsetMs / 1000L
        val hrs = (secs / 3600).toInt()
        val mins = ((abs(secs) % 3600) / 60).toInt()
        // POSIX sign is reversed: UTC+8 → "LCL-8"
        val posixHrs = -hrs
        val sign = if (posixHrs >= 0) "+" else "-"
        return if (mins != 0) {
            "LCL$sign${abs(posixHrs)}:${"%02d".format(mins)}"
        } else {
            "LCL$sign${abs(posixHrs)}"
        }
    }

    /**
     * Recompute TZ and update customEnvironment. Returns the new TZ string.
     * Callers should also propagate the new value to live shells via
     * [ExecutionCoordinator.broadcastTimezoneChange].
     */
    fun updateTimezone(): String {
        val tz = guestTz()
        customEnvironment["TZ"] = tz
        Log.i(TAG, "Updated TZ=$tz")
        return tz
    }

    /**
     * Rewrite guest `/etc/localtime` after a timezone change. [updateTimezone]
     * only updates the env var used by new shells; glibc `date` and Python
     * fall back to the symlink, which otherwise stays on the zone from boot.
     */
    suspend fun syncHostTimezoneFiles() {
        if (rootfsManagerRef == null) return
        rootfsManager.applyHostTimezone()
    }

    /**
     * Env-variable keys for HTTP proxy injection. All six are always set as a
     * block — even when no system proxy is configured the values are empty
     * strings, which (a) signals "no proxy" to curl/wget/pip/npm (they treat
     * empty as unset) and (b) lets a proxy-disabled transition overwrite any
     * previously exported value in a live shell without a separate `unset`.
     */
    private val PROXY_KEYS = listOf(
        "http_proxy", "https_proxy",
        "HTTP_PROXY", "HTTPS_PROXY",
        "no_proxy", "NO_PROXY",
    )

    /** Standard bypass list for localhost traffic — matches the `curl` convention. */
    private const val PROXY_NO_PROXY = "localhost,127.0.0.1,::1"

    /**
     * Read the system HTTP proxy configuration and produce the env-var block
     * to inject into every sandboxed process. Returns all six keys even when
     * no proxy is set (values are empty strings) so callers can unconditionally
     * `export` the block and get the right behavior on both transitions:
     *
     *   proxy set → values carry http://host:port
     *   proxy unset → values are empty, tools fall back to direct connection
     */
    fun systemProxyEnv(context: Context): Map<String, String> {
        val proxyUri = try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val info = cm?.defaultProxy
            if (info != null && info.host.isNotBlank() && info.port > 0) {
                "http://${info.host}:${info.port}"
            } else {
                ""
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read system proxy: ${t.message}")
            ""
        }

        val out = linkedMapOf<String, String>()
        for (key in PROXY_KEYS) {
            out[key] = when (key) {
                "no_proxy", "NO_PROXY" -> if (proxyUri.isNotEmpty()) PROXY_NO_PROXY else ""
                else -> proxyUri
            }
        }
        return out
    }

    /**
     * Recompute proxy env vars and update customEnvironment. Returns the map
     * that was written so callers can propagate to live shells via
     * [ExecutionCoordinator.broadcastProxyChange].
     */
    fun updateProxy(context: Context): Map<String, String> {
        val env = SandboxHttpProxy.envBlock() ?: systemProxyEnv(context)
        customEnvironment.putAll(env)
        val hasProxy = env["http_proxy"].orEmpty().isNotEmpty()
        Log.i(TAG, "Updated proxy — ${if (hasProxy) "active" else "cleared"}")
        return env
    }

    /**
     * Build the full proot command line for a given shell command.
     *
     * Produces:
     * ```
     * <proot> -0 --link2symlink -r <rootfs> -b /dev -b /proc -b /sys -w /root
     *         [-b <host>:<linux> ...for each bind mount]
     *         /bin/bash -c "<command>"
     * ```
     */
    fun buildProotCommand(shellCommand: String): List<String> {
        check(isBooted) { "PRootKernel.boot() must be called before building commands" }

        val cmd = commonArgv(
            prootPath = rootfsManager.prootBinary.absolutePath,
            rootfsDir = rootfsManager.rootfsDir.absolutePath,
            bindMounts = bindMounts,
            includeSys = true,
            includeNativeOffload = true,
        )

        // [T-android-fake-netlink] Emulate rtnetlink inside the sandbox.
        //
        // Android's untrusted_app SELinux domain may not create an
        // AF_NETLINK/NETLINK_ROUTE socket, and the refusal comes from the real
        // kernel — so anything that enumerates interfaces dies on startup.
        // Go's net.Interfaces() reports
        //   route ip+net: netlinkrib: permission denied
        // which is what takes tailscale/tsnet-based tools out of service.
        // With this flag proot answers rtnetlink itself with an EMPTY
        // interface list, which is enough for those callers to start.
        //
        // ⚠️ INTERNAL TESTING ONLY, currently unconditional and with no user
        // control. Before this ships it needs a decision on exposure, because
        // it is a deliberate lie to guest programs about the machine they run
        // on: "no interfaces at all" satisfies a caller that only needs the
        // enumeration to succeed, but a caller that then picks a source
        // interface or binds a local address fails LATER instead of at
        // startup — a worse failure, not a better one.
        cmd.add("--fake-netlink")

        // [FEAT-261021-11] Transparent forwarding of TCP connections that
        // ignore proxy variables (ssh, nc, ...) per Settings > Network. proot
        // reads the routes file on each connect(); while the app keeps it
        // deleted (the default) nothing is touched. Passed only to a proot
        // that knows the option - an older binary would reject it.
        cmd.addAll(com.openminis.app.network.ShellTransparentNet.prootArgs(rootfsManager.prootBinary))

        // Shell command
        cmd.add("/bin/bash")
        cmd.add("-c")
        cmd.add(GuestLimits.wrap(shellCommand))

        Log.d(TAG, "proot cmd: ${cmd.take(cmd.size - 1).joinToString(" ")} <shellCommand ${shellCommand.length} bytes>")
        return cmd
    }

    /** Subdirs that live under `minis-sessions/<sessionId>/` rather than the global pool. */
    private val perSessionSubdirs = SessionMounts.SESSION_SUBDIRS.toSet()

    /**
     * Resolve a `/var/minis/...` Linux path against the same host directory the
     * session shell bind-mounts. Use this when the caller knows the owning
     * session (file tools, chat link resolver, file preview). The global
     * [bindMounts] map is last-writer-wins and must not be used for per-session
     * paths — that split is what made `file_write` and `shell_execute` see two
     * different `/var/minis/workspace` trees.
     *
     * Falls back to [resolveHostPath] for paths this layout does not own
     * (rootfs files, external SAF mounts).
     */
    fun resolveSessionHostPath(sessionId: String, linuxPath: String, context: Context): File? {
        if (!linuxPath.startsWith("/var/minis/")) return resolveHostPath(linuxPath)
        val rest = linuxPath.removePrefix("/var/minis/")
        val slash = rest.indexOf('/')
        val subdir = if (slash < 0) rest else rest.substring(0, slash)
        if (subdir !in perSessionSubdirs) return resolveHostPath(linuxPath)
        val sessionBase = File(context.filesDir, "minis-sessions/$sessionId/$subdir")
        val tail = if (slash < 0) "" else rest.substring(slash + 1)
        return if (tail.isEmpty()) sessionBase else File(sessionBase, tail)
    }

    /**
     * Resolve a Linux path to a host filesystem File by checking bind mounts.
     * Returns null if no matching mount is found, or if `..` walks out of the
     * matched bind root / rootfs (that is how one session's file tool used to
     * read another's private tree).
     *
     * [T-path-resolver] Bind-map prefix match delegated to [PathResolver]
     * (#22); longest-prefix + [SessionWorkspace.staysInside] semantics
     * unchanged. The rootfs fallback stays here — it is the container root,
     * not a bind mapping, and exists only once [boot] has run.
     */
    fun resolveHostPath(linuxPath: String): File? {
        // Check bind mounts (longest prefix match)
        val sorted = bindMounts.keys.sortedByDescending { it.length }
        for (mountPoint in sorted) {
            if (linuxPath == mountPoint || linuxPath.startsWith("$mountPoint/")) {
                val hostBase = bindMounts[mountPoint]!!
                val relativePath = linuxPath.removePrefix(mountPoint).removePrefix("/")
                return if (relativePath.isEmpty()) {
                    File(hostBase)
                } else {
                    File(hostBase, relativePath)
                }
            }
        }

        // [T-android-session-private-mounts] Per-session path with no session
        // context: the legacy "most recent session" answer (see
        // [legacySessionId]). Logged so the remaining callers stay findable.
        if (isPerSessionPath(linuxPath)) {
            val sid = legacySessionId
            val filesDir = legacyFilesDir
            if (sid != null && filesDir != null) {
                legacyResolveCount++
                val rest = linuxPath.removePrefix("/var/minis/")
                Log.d(TAG, "legacy session resolve $linuxPath -> session $sid")
                return File(filesDir, "minis-sessions/$sid/$rest")
            }
        }

        // Fallback: resolve relative to rootfs
        if (!::rootfsManager.isInitialized) return null
        val stripped = linuxPath.removePrefix("/")
        return if (stripped.isEmpty()) rootfsManager.rootfsDir else File(rootfsManager.rootfsDir, stripped)
    }

    /**
     * Create a stub executable inside the rootfs for every registered
     * native_offload handler. The shell needs to find *something* on PATH
     * to trigger an execve — proot's native_offload extension intercepts
     * that execve before the stub actually runs.
     */
    private fun installHandlerStubs(rootfsDir: File) {
        val binDir = File(rootfsDir, "usr/local/bin").also { it.mkdirs() }
        var created = 0
        var existed = 0
        var upgraded = 0
        for (name in NativeOffloadServer.registeredHandlers) {
            val stub = File(binDir, name)
            val want = HandlerStub.content(name)
            if (stub.exists()) {
                // [T-native-offload-bind] Upgrade only our own earlier stub; a
                // file the user replaced is left alone.
                val have = runCatching { stub.readText() }.getOrNull()
                if (have == HandlerStub.LEGACY_CONTENT) {
                    stub.writeText(want)
                    stub.setExecutable(true, false)
                    upgraded++
                } else {
                    existed++
                }
                continue
            }
            stub.writeText(want)
            stub.setExecutable(true, false)
            created++
        }
        Log.d(TAG, "installHandlerStubs dir=${binDir.absolutePath} created=$created upgraded=$upgraded existed=$existed")

        installShellWrappers(binDir)
    }

    /**
     * Install /usr/local/bin/ wrapper scripts that work around Android-specific
     * sandbox limitations. These take precedence over /bin/busybox in PATH.
     *
     * top: Android's hidepid=2 + SELinux blocks reads of /proc/<other_pid>/stat
     * for non-system UIDs, so plain `top` fails with "can't open 'stat': Permission
     * denied". Restrict it transparently to the PIDs we can actually read.
     *
     * Always rewritten so improvements ship with each app update.
     */
    private fun installShellWrappers(binDir: File) {
        // busybox `top` walks all of /proc and aborts on the first unreadable
        // /proc/<pid>/stat (Android sandbox blocks reads of other UIDs' procfs).
        // busybox in this rootfs doesn't accept `-p PIDS` either. Workaround:
        // simulate `top` with `ps` in a refresh loop, scoped to our session
        // (only PIDs whose /proc/<pid>/stat is actually readable by us).
        val topWrapper = File(binDir, "top")
        topWrapper.writeText(
            """#!/bin/sh
            |# Auto-installed by MinisApp PRootKernel.
            |# busybox top walks all of /proc and aborts on the first unreadable
            |# entry under Android's procfs hidepid restrictions, and this build
            |# of busybox doesn't accept `-p`. Emulate `top` with `ps` over the
            |# PIDs we can actually inspect.
            |
            |# Parse a few common top-style flags so existing muscle memory works.
            |delay=2
            |iters=-1
            |batch=0
            |while [ ${'$'}# -gt 0 ]; do
            |    case "${'$'}1" in
            |        -d) delay=${'$'}2; shift 2;;
            |        -n) iters=${'$'}2; shift 2;;
            |        -b) batch=1; shift;;
            |        -h|--help)
            |            echo "Usage: top [-b] [-n COUNT] [-d SECONDS]"
            |            exit 0;;
            |        *) shift;;
            |    esac
            |done
            |
            |saved_stty=""
            |on_exit() {
            |    [ ${'$'}batch -eq 0 ] && printf '\033[?25h'
            |    [ -n "${'$'}saved_stty" ] && stty "${'$'}saved_stty" 2>/dev/null
            |}
            |trap on_exit INT TERM EXIT
            |
            |list_readable_pids() {
            |    for d in /proc/[0-9]*; do
            |        [ -r "${'$'}d/stat" ] && printf '%s\n' "${'$'}{d##*/}"
            |    done
            |}
            |
            |render_once() {
            |    pids=${'$'}(list_readable_pids | tr '\n' ',' | sed 's/,${'$'}//')
            |    if [ -z "${'$'}pids" ]; then
            |        echo "top: no readable processes in /proc (Android sandbox)"
            |        return
            |    fi
            |    uptime_s=${'$'}(awk '{print int(${'$'}1)}' /proc/uptime 2>/dev/null)
            |    [ -z "${'$'}uptime_s" ] && uptime_s=0
            |    days=${'$'}((uptime_s / 86400))
            |    hours=${'$'}(((uptime_s % 86400) / 3600))
            |    mins=${'$'}(((uptime_s % 3600) / 60))
            |    visible=${'$'}(echo "${'$'}pids" | tr ',' '\n' | wc -l)
            |    printf 'top — up %dd %02d:%02d  visible processes: %d (own session only)\n' "${'$'}days" "${'$'}hours" "${'$'}mins" "${'$'}visible"
            |    printf '%s\n' '  PID USER     STAT  RSS  PPID COMMAND'
            |    /bin/busybox ps -o pid,user,stat,rss,ppid,comm 2>/dev/null \
            |        | awk -v pids=",${'$'}pids," 'NR==1 {next} {if (index(pids,","${'$'}1",")) print "  " ${'$'}0}'
            |}
            |
            |if [ ${'$'}batch -eq 1 ]; then
            |    count=0
            |    while [ ${'$'}iters -lt 0 ] || [ ${'$'}count -lt ${'$'}iters ]; do
            |        render_once
            |        count=${'$'}((count + 1))
            |        [ ${'$'}iters -ge 0 ] && [ ${'$'}count -ge ${'$'}iters ] && break
            |        sleep "${'$'}delay"
            |    done
            |    exit 0
            |fi
            |
            |# Interactive mode: clear screen + redraw each interval. Exits on
            |# Ctrl+C OR when the user presses 'q' / 'Q'. We put the TTY into
            |# raw, no-echo mode so single keypresses are read without Enter.
            |if [ -t 0 ]; then
            |    saved_stty=${'$'}(stty -g 2>/dev/null)
            |    stty -echo -icanon min 0 time 0 2>/dev/null
            |fi
            |printf '\033[?25l'
            |count=0
            |while [ ${'$'}iters -lt 0 ] || [ ${'$'}count -lt ${'$'}iters ]; do
            |    printf '\033[H\033[2J'
            |    render_once
            |    count=${'$'}((count + 1))
            |    [ ${'$'}iters -ge 0 ] && [ ${'$'}count -ge ${'$'}iters ] && break
            |    # Sleep in small slices so 'q' is responsive within ~0.1s.
            |    end=${'$'}((${'$'}(date +%s) + delay))
            |    while [ ${'$'}(date +%s) -lt ${'$'}end ]; do
            |        if [ -t 0 ]; then
            |            ch=${'$'}(dd bs=1 count=1 2>/dev/null)
            |            case "${'$'}ch" in q|Q) exit 0;; esac
            |        fi
            |        sleep 0.1
            |    done
            |done
            |""".trimMargin()
        )
        topWrapper.setExecutable(true, false)
        Log.d(TAG, "installShellWrappers: /usr/local/bin/top installed")
    }

    /**
     * T219-4: install /usr/local/bin/ wrappers for the common file-writing
     * commands so a write whose target is under an effectively-read-only mount
     * fails loudly in the shell (mirrors how iOS `MountedFolderCoordinator`
     * throws `ReadOnlyMountError` before touching disk), instead of the write
     * silently no-op'ing on ROMs that shadow blocked writes.
     *
     * The list of read-only linux prefixes is written to a config file the
     * wrappers source at run time, so re-mounting / toggling writability just
     * rewrites the config — no rootfs churn. When there are no read-only mounts
     * the wrappers are removed entirely so they add zero overhead in the common
     * case (every argument would pass the check anyway).
     *
     * Coverage note ([T-mount-guard-bypass]): this catches the argv-target
     * commands agents actually use (touch/cp/mv/tee/mkdir/rm/dd/ln/…), and the
     * candidate write target is CANONICALISED with `realpath -m` before matching,
     * so `..` hops, relative paths, symlinks-out-of-the-jail and `dd of=…` no
     * longer slip past the old literal `"$prefix"`-prefixed glob match. `-T` /
     * `--target-directory` indirection is peeled, and when a real path argument
     * cannot be canonicalised the wrapper FAILS CLOSED (denies).
     *
     * Residual holes this wrapper structurally CANNOT close (argv-only,
     * installed per-command):
     *  - a program outside the guarded argv names writing the tree directly
     *    (an interpreter like `python -c`, or an unwrapped binary);
     *  - shell redirection / heredoc targets (`> /var/minis/mounts/<ro>/f`) —
     *    opened by the calling shell, never passed through this argv. proot
     *    forwards the open(2) to the host FS, which returns EACCES for a
     *    genuinely read-only SAF view, but the wrapper cannot see the path;
     *  - a file operand that begins with `-` (treated as a flag, skipped).
     * These are named here so the next reader does not mistake the guard for a
     * sandbox-wide invariant. The guarded trees are SAF-mounted user data, so the
     * defense is layered with the FileWriteTool/FileEditTool host-side guard.
     */
    private fun installMountWriteGuards(context: Context, readOnlyLinuxPrefixes: List<String>) {
        val rootfs = try {
            RootfsManager.getInstance(context).rootfsDir
        } catch (t: Throwable) {
            return
        }
        val binDir = File(rootfs, "usr/local/bin").also { it.mkdirs() }
        val guardedCmds = listOf("touch", "tee", "cp", "mv", "mkdir", "rm", "rmdir", "ln", "dd")
        val configFile = File(rootfs, "var/minis/.mount-readonly-prefixes")

        if (readOnlyLinuxPrefixes.isEmpty()) {
            // No read-only mounts — remove the config + wrappers so plain busybox
            // commands run unimpeded.
            runCatching { configFile.delete() }
            for (name in guardedCmds) {
                val w = File(binDir, name)
                if (w.exists() && w.readText().contains(GUARD_MARKER)) w.delete()
            }
            Log.i(TAG, "installMountWriteGuards: no read-only mounts, guards cleared")
            return
        }

        configFile.parentFile?.mkdirs()
        configFile.writeText(readOnlyLinuxPrefixes.joinToString("\n", postfix = "\n"))

        for (name in guardedCmds) {
            val wrapper = File(binDir, name)
            wrapper.writeText(
                """#!/bin/sh
                |# $GUARD_MARKER — reject writes into read-only mounted folders.
                |# Auto-installed by MinisApp PRootKernel (T219-4, T-mount-guard-bypass).
                |cfg=/var/minis/.mount-readonly-prefixes
                |if [ -f "${'$'}cfg" ]; then
                |    if command -v realpath >/dev/null 2>&1; then have_rp=1; else have_rp=0; fi
                |    # canonicalise a write target and match it against every
                |    # read-only prefix; realpath resolves '..'/symlinks and works
                |    # on not-yet-existing paths. Fail closed when a real path
                |    # argument cannot be canonicalised.
                |    check() {
                |        t="${'$'}1"
                |        [ -n "${'$'}t" ] || return 0
                |        if [ "${'$'}have_rp" = 1 ]; then
                |            c="${'$'}(realpath -m -- "${'$'}t" 2>/dev/null)"
                |            if [ -z "${'$'}c" ]; then
                |                echo "$name: ${'$'}t: read-only mounted folder — target could not be resolved (write blocked)" >&2
                |                exit 1
                |            fi
                |        else
                |            c="${'$'}t"
                |        fi
                |        while IFS= read -r prefix; do
                |            [ -z "${'$'}prefix" ] && continue
                |            case "${'$'}c" in
                |                "${'$'}prefix"|"${'$'}prefix"/*)
                |                    echo "$name: ${'$'}t: read-only mounted folder — writes are disabled (toggle in Settings → Mount External Folders)" >&2
                |                    exit 1;;
                |            esac
                |        done < "${'$'}cfg"
                |        return 0
                |    }
                |    expect=0
                |    for arg in "${'$'}@"; do
                |        if [ "${'$'}expect" = 1 ]; then expect=0; check "${'$'}arg"; continue; fi
                |        case "${'$'}arg" in
                |            -T|--target-directory) expect=1;;
                |            --target-directory=*) check "${'$'}{arg#--target-directory=}";;
                |            of=*) check "${'$'}{arg#of=}";;
                |            -*) : ;;
                |            *) check "${'$'}arg";;
                |        esac
                |    done
                |fi
                |exec /bin/busybox $name "${'$'}@"
                |""".trimMargin(),
            )
            wrapper.setExecutable(true, false)
        }
        Log.i(
            TAG,
            "installMountWriteGuards: installed for ${guardedCmds.size} cmds, " +
                "readOnlyPrefixes=${readOnlyLinuxPrefixes.joinToString(",")}",
        )
    }

    /**
     * Get the cache directory for PROOT_TMP_DIR.
     * Must be called after boot().
     */
    internal fun getProotTmpDir(context: Context): File {
        val tmpDir = File(context.cacheDir, "proot-tmp")
        tmpDir.mkdirs()
        return tmpDir
    }
}
