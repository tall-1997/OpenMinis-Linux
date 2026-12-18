package com.openminis.app.sandbox

import com.openminis.app.logging.AppLogger

/**
 * [T-plan-verify-command] Thin suspend seam over [ExecutionCoordinator.execute]
 * for host-side acceptance checks (goal completion verification).
 *
 * Why a seam and not a direct call: the verifier's tool layer must stay
 * JVM-testable without an Android runtime. [ExecutionCoordinator] requires
 * init(Context) and a live PRoot shell; unit tests swap [runner] with a fake
 * that returns canned (exit, timedOut, tail) triples. Production installs
 * the default runner once at App start (see [installDefaultRunner]).
 *
 * Contract mirrors what the verifier needs, not the full CommandResult:
 * exit 0 = confirm; anything else (including timeout / refused / lost shell)
 * = reject, with a bounded output tail so the rejection reason stays readable.
 */
object ExecutionCoordinatorRunner {

    private const val TAG = "ExecCoordRunner"

    /** Max characters of command output carried into a rejection reason. */
    private const val MAX_TAIL_CHARS = 800

    /**
     * A check executor: runs [command] in session [sessionId]'s sandbox with
     * a [timeoutMs] ceiling. Returns (exitCode|null-when-it-never-ran,
     * timedOut, output-tail).
     */
    fun interface CheckRunner {
        suspend fun run(sessionId: String, command: String, timeoutMs: Long): Triple<Int?, Boolean, String>
    }

    @Volatile
    private var runner: CheckRunner? = null

    /** True when a runner is installed (production or test). */
    val isReady: Boolean get() = runner != null

    /**
     * Install the production runner. Idempotent; also callable from tests
     * that want the real shape. The runner routes through
     * [ExecutionCoordinator.execute] with its own timeout and reads
     * CommandResult TimedOut — exit 124 alone is NOT a timeout verdict
     * (a user command may legally exit 124).
     */
    fun installDefaultRunner() {
        runner = CheckRunner { sessionId, command, timeoutMs ->
            val result = ExecutionCoordinator.execute(
                sessionId = sessionId,
                command = command,
                timeout = timeoutMs,
                resourceClass = SandboxResourceGate.ResourceClass.AUTO,
            )
            Triple(
                result.exitCode.takeIf { result.completed || result.exitCode == 0 },
                result.timedOut,
                result.output.take(MAX_TAIL_CHARS),
            )
        }
    }

    /** Test seam: install a fake runner. Pass null to reset. */
    fun installRunnerForTest(fake: CheckRunner?) {
        runner = fake
    }

    /**
     * Run one acceptance check. Returns the "did not run" triple when no
     * runner is installed or the command throws — a broken gate is not a
     * passed gate, and the verifier's reason text carries the cause.
     */
    suspend fun verifiedRun(sessionId: String, command: String, timeoutMs: Long): Triple<Int?, Boolean, String> {
        val r = runner ?: return Triple(null, false, "host runner unavailable — check did not run")
        return try {
            r.run(sessionId, command, timeoutMs)
        } catch (e: Exception) {
            AppLogger.warning(TAG, "acceptance check crashed: ${e.message}")
            Triple(null, false, "check crashed: ${e.message ?: "unknown error"}")
        }
    }
}
