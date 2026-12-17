package com.openminis.app.tools

import android.content.Context
import com.openminis.app.data.model.AgentToolDefinition
import com.openminis.app.data.model.AgentToolParam
import com.openminis.app.goal.GoalCompletionVerifier
import com.openminis.app.goal.GoalContinuation
import com.openminis.app.goal.GoalManager
import org.json.JSONObject

object GoalTool {
    const val NAME = "update_goal"

    fun definition() = AgentToolDefinition(
        name = NAME,
        // [T-goal-created-with-plan] The model can now CREATE the Goal, which
        // the harness it mirrors also allows (create_goal): a long-running
        // objective must be recorded, not remembered. Pause/resume/clear stay
        // user-only — they control whether the session keeps working, and that
        // is the human's decision.
        // [T-goal-model-origin] A different objective supersedes the model's
        // OWN previous Goal (a finished task must not keep steering new ones);
        // an objective the human wrote is never replaced.
        // [T-goal-tool-clear] op=clear is the delete the tool lacked: a
        // finished or replaced task must be removable by the agent, otherwise
        // the row survives and keeps mounting into later requests.
        description = "Read, create, update or clear the current session Goal. op=get reads it; " +
            "op=create records THIS task's Goal. Repeating the same objective is idempotent; a different " +
            "objective replaces a Goal the model itself wrote earlier (unless the human paused it), so a " +
            "finished task never keeps steering the next one. A Goal written by the human is never " +
            "overwritten by op=create. " +
            "op=clear DELETES the Goal (any status except paused) — use it when the task it described is " +
            "over or has been replaced and you are about to record a different objective; a Goal the human " +
            "paused is refused on purpose, report the conflict instead of forcing it. " +
            "op=complete and op=blocked report outcome. op=complete is VERIFIED by the " +
            "host: while the plan board still has pending or failed steps the completion is " +
            "rejected and the Goal stays active — the tool result tells you what the board " +
            "still owes. After repeated rejections the host accepts the call and records its " +
            "objection. " +
            "Creating the task board with agent_plan already records the Goal from its objective — call " +
            "op=create explicitly only for a long-running objective that has no board. " +
            "You may never pause or resume the Goal: those control whether the session keeps working, " +
            "and that is the user's decision.",
        parameters = mapOf(
            "tool_title" to AgentToolParam("string", "Short status text shown to the user."),
            "op" to AgentToolParam(
                "string",
                "Operation",
                enumValues = listOf("get", "create", "complete", "blocked", "clear"),
            ),
            "objective" to AgentToolParam(
                "string",
                "Required for op=create: the completion objective plus its acceptance criteria — one " +
                    "criterion per line after the objective sentence (e.g. 'migrate auth to v2\n" +
                    "acceptance: unit tests green\nacceptance: no regression on login flow'). Rendered into " +
                    "<goal_context> every request and quoted by goal-drift nudges.",
            ),
            "token_budget" to AgentToolParam("integer", "Optional positive token budget for op=create."),
            "condition" to AgentToolParam("string", "Specific unmet condition when op=blocked; repeated identical reports are counted."),
        ),
        required = listOf("op"),
        propertyOrdering = listOf("tool_title", "op", "objective", "token_budget", "condition"),
    )

    /**
     * [T-goal-completion-verifier] [context] is how op=complete reaches the
     * plan board: the verifier arbitrates the board layer, so the dispatcher
     * passes the session's Context through and the board statuses are read
     * here (empty when there is no Context — JVM tests drive the manager
     * seam directly instead).
     */
    private fun planStatuses(sessionId: String, context: Context?): List<String> {
        context ?: return emptyList()
        // [T-goal-verifier-unreadable-board] An UNREADABLE board must never look
        // like an EMPTY board. AgentPlanStore.loadLocked deliberately throws on a
        // corrupt/unreadable file (see [T-plan-store-silent-loss]); swallowing
        // that here turned a broken gate into a passed one — the verifier read
        // an empty list, took the "no board to check" branch and accepted the
        // completion on the model's word alone. Reading is still best-effort in
        // the sense that it cannot crash the tool, but the failure is now
        // REPORTED: the throw reaches execute()'s catch and becomes a failed
        // tool result the model must deal with.
        return AgentPlanStore.list(sessionId, context).map { it.status }
    }

    /**
     * [T-plan-verify-command] Run every done step's acceptance check in the
     * session sandbox. Called ONLY after the board reads all-done — a failed
     * or pending board rejects on statuses alone, so no sandbox time is spent
     * on a board that already failed its cheap check. Each command runs with
     * a 30s ceiling: an acceptance check is a gate, not a build; a check that
     * needs minutes is mis-declared by the model and the timeout verdict
     * names it as such. A crashed/lost shell (runner == null or exit null)
     * reports "did not run" — an unverifiable step is NOT a passed step (the
     * model cannot paper over a broken gate by crashing it).
     */
    private suspend fun runStepVerifications(
        sessionId: String,
        context: Context?,
    ): List<GoalCompletionVerifier.StepVerification> {
        context ?: return emptyList()
        // [T-goal-verifier-unreadable-board] Same rule as planStatuses: a failed
        // read must not become "no acceptance checks declared". It throws here
        // and the tool result reports it.
        val steps = AgentPlanStore.list(sessionId, context)
        val toCheck = steps.filter { it.status == "done" && it.verifyCommand.isNotBlank() }
        if (toCheck.isEmpty()) return emptyList()
        return toCheck.map { step ->
            val (exit, timedOut, tail) = com.openminis.app.sandbox.ExecutionCoordinatorRunner.verifiedRun(
                sessionId = sessionId,
                command = step.verifyCommand,
                timeoutMs = VERIFY_COMMAND_TIMEOUT_MS,
            )
            GoalCompletionVerifier.StepVerification(
                title = step.title,
                command = step.verifyCommand,
                exitCode = exit,
                timedOut = timedOut,
                outputTail = tail,
            )
        }
    }

    /** [T-plan-verify-command] Acceptance-check wall clock: a gate, not a build. */
    private const val VERIFY_COMMAND_TIMEOUT_MS = 30_000L

    suspend fun execute(
        argsJson: String,
        sessionId: String,
        manager: GoalManager,
        context: Context? = null,
    ): ToolExecutionResult {
        return try {
            val args = JSONObject(argsJson)
            val op = args.optString("op")
            if (op == "clear") {
                // [T-goal-tool-clear] Deletion has no state to render afterwards,
                // so it returns its own result instead of the shared render path.
                val cleared = manager.clearByModel(sessionId)
                val title = args.optString("tool_title", "Goal")
                return if (cleared) {
                    ToolExecutionResult("Goal cleared.", true, toolTitle = title)
                } else {
                    ToolExecutionResult(
                        "Goal not cleared: none exists, or the human paused it — a paused Goal is theirs to " +
                            "resume or clear; report the conflict instead of forcing it.",
                        false,
                        toolTitle = title,
                    )
                }
            }
            val goal = when (op) {
                "get" -> manager.get(sessionId)
                "create" -> {
                    val objective = args.optString("objective").trim()
                    if (objective.isEmpty()) {
                        return ToolExecutionResult(
                            "Goal error: op=create needs objective — one sentence stating what the task must achieve",
                            false,
                            toolTitle = args.optString("tool_title", "Goal"),
                        )
                    }
                    val budget = if (args.has("token_budget")) args.optLong("token_budget").takeIf { it > 0 } else null
                    manager.createByModel(sessionId, objective, budget)
                }
                "complete" -> {
                    // [T-goal-completion-verifier] The host verifies before
                    // the completion lands: a rejected call leaves the Goal
                    // row untouched (it stays ACTIVE) and the tool result
                    // carries the verifier's reason back to the model — the
                    // rejection's only channel. After
                    // [GoalCompletionVerifier.MAX_REJECTIONS] rejections the
                    // call is accepted anyway and the verifier's standing
                    // objection rides the receipt.
                    //
                    // [T-plan-verify-command] Two-layer arbitration: the
                    // board's statuses first (cheap), and only when every
                    // step reads done do the declared verify_commands run in
                    // the sandbox (30s ceiling each). A failing check rejects
                    // exactly like a pending step — same counter, same forced
                    // limit, same reason channel.
                    val statuses = planStatuses(sessionId, context)
                    val stepVerifications = if (statuses.isNotEmpty() && statuses.all { it == "done" }) {
                        runStepVerifications(sessionId, context)
                    } else {
                        emptyList()
                    }
                    when (val outcome = manager.completeByModelVerified(sessionId, statuses, stepVerifications)) {
                        is GoalManager.VerifiedCompletion.Rejected ->
                            return ToolExecutionResult(
                                outcome.verification.reason ?: "Completion rejected by host verification",
                                false,
                                toolTitle = args.optString("tool_title", "Goal"),
                            )
                        is GoalManager.VerifiedCompletion.Forced ->
                            return ToolExecutionResult(
                                manager.render(outcome.goal) + "\n" + outcome.forcedReason,
                                true,
                                toolTitle = args.optString("tool_title", "Goal"),
                            )
                        // Accepted falls through to the shared render path.
                        is GoalManager.VerifiedCompletion.Accepted -> outcome.goal
                    }
                }
                "blocked" -> manager.updateByModel(sessionId, "blocked", args.optString("condition").takeIf(String::isNotBlank))
                else -> return ToolExecutionResult("Invalid Goal operation", false)
            }
            ToolExecutionResult(manager.render(goal), true, toolTitle = args.optString("tool_title", "Goal"))
        } catch (error: Exception) {
            ToolExecutionResult("Goal error: ${error.message ?: "invalid request"}", false)
        }
    }
}
