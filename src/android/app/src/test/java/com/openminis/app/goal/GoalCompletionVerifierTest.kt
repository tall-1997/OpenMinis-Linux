package com.openminis.app.goal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [T-goal-completion-verifier] The host verifier's decision matrix for
 * `update_goal(op=complete)`. The plan board is the one structured signal
 * the host can read; the objective itself is free text with no parsed
 * acceptance criteria, so a session with no board passes on the strength of
 * the model's call (the honest boundary).
 */
class GoalCompletionVerifierTest {

    @Test fun `no board maintains the status quo and allows completion`() {
        val v = GoalCompletionVerifier.verifyCompletion(emptyList())
        assertTrue(v.allowed)
        assertNull(v.reason)
    }

    @Test fun `board with every step done and none failed allows completion`() {
        val v = GoalCompletionVerifier.verifyCompletion(listOf("done", "done", "done"))
        assertTrue(v.allowed)
        assertNull(v.reason)
    }

    @Test fun `board with a pending step rejects completion and names the progress`() {
        val v = GoalCompletionVerifier.verifyCompletion(listOf("done", "pending", "pending"))
        assertFalse(v.allowed)
        assertTrue(v.reason!!.contains("1/3 done"))
        assertTrue(v.reason.contains("pending") || v.reason.contains("do not re-report"))
    }

    @Test fun `board with a failed step rejects completion and names the failure`() {
        val v = GoalCompletionVerifier.verifyCompletion(listOf("done", "failed"))
        assertFalse(v.allowed)
        assertTrue(v.reason!!.contains("1/2 done"))
        assertTrue(v.reason.contains("1 failed"))
    }

    @Test fun `a single all-failed board rejects completion`() {
        val v = GoalCompletionVerifier.verifyCompletion(listOf("failed", "failed"))
        assertFalse(v.allowed)
        assertTrue(v.reason!!.contains("0/2 done"))
        assertTrue(v.reason.contains("2 failed"))
    }

    @Test fun `rejection limit matches the blocked confirmations`() {
        // Same number as the blocked-condition confirmations: three host
        // verdicts in a row mean the verifier and the model disagree
        // persistently, and dead-locking the Goal helps nobody.
        org.junit.Assert.assertEquals(
            GoalStateMachine.BLOCKED_CONFIRMATIONS,
            GoalCompletionVerifier.MAX_REJECTIONS,
        )
    }

    @Test fun `forced acceptance reason records the standing objection`() {
        val r = GoalCompletionVerifier.forcedAcceptanceReason(listOf("done", "pending", "failed"))
        assertTrue(r.contains("3 attempts"))
        assertTrue(r.contains("1/3 done"))
        assertTrue(r.contains("1 failed"))
        // Empty board never forces (it never rejects either).
        org.junit.Assert.assertEquals("", GoalCompletionVerifier.forcedAcceptanceReason(emptyList()))
    }
}

/**
 * [T-plan-verify-command] The command layer of the completion verifier:
 * after the board reads all-done, each step's `verify_command` must have
 * run exit-0 in the sandbox. The verifier is a pure function over the
 * outcomes the tool layer produced.
 */
class GoalCompletionVerifierCommandTest {

    private fun check(
        exit: Int?,
        timedOut: Boolean = false,
        tail: String = "",
    ) = GoalCompletionVerifier.StepVerification(
        title = "build apk",
        command = "ls -l out.apk",
        exitCode = exit,
        timedOut = timedOut,
        outputTail = tail,
    )

    @Test fun `all-done board with no checks maintains the status quo`() {
        val v = GoalCompletionVerifier.verifyCompletion(listOf("done", "done"), emptyList())
        assertTrue(v.allowed)
        assertNull(v.reason)
    }

    @Test fun `exit-0 check confirms the step`() {
        val v = GoalCompletionVerifier.verifyCompletion(listOf("done"), listOf(check(0)))
        assertTrue(v.allowed)
    }

    @Test fun `non-zero exit rejects and names step command and code with output tail`() {
        val v = GoalCompletionVerifier.verifyCompletion(
            listOf("done"),
            listOf(check(2, tail = "ls: cannot access 'out.apk': No such file or directory")),
        )
        assertFalse(v.allowed)
        val r = v.reason!!
        assertTrue(r.contains("build apk"))
        assertTrue(r.contains("ls -l out.apk"))
        assertTrue(r.contains("exited 2"))
        assertTrue(r.contains("No such file"))
    }

    @Test fun `timeout rejects naming the timeout`() {
        val v = GoalCompletionVerifier.verifyCompletion(listOf("done"), listOf(check(null, timedOut = true)))
        assertFalse(v.allowed)
        assertTrue(v.reason!!.contains("timed out"))
    }

    @Test fun `did-not-run rejects — a broken gate is not a passed gate`() {
        val v = GoalCompletionVerifier.verifyCompletion(
            listOf("done"),
            listOf(check(null, tail = "host runner unavailable — check did not run")),
        )
        assertFalse(v.allowed)
        assertTrue(v.reason!!.contains("did not run"))
    }

    @Test fun `one failing check among several names the others`() {
        val ok = GoalCompletionVerifier.StepVerification("tests", "npm test", 0)
        val bad = check(1)
        val v = GoalCompletionVerifier.verifyCompletion(listOf("done", "done"), listOf(ok, bad))
        assertFalse(v.allowed)
        assertTrue(v.reason!!.contains("build apk"))
        assertTrue(v.reason!!.contains("Also failing") || v.reason!!.contains("tests").not())
    }

    @Test fun `pending board still rejects on statuses alone without running checks`() {
        // The command layer never even sees a not-all-done board (the tool
        // layer gates on statuses first) — but if it did, the board verdict
        // wins and no check output is quoted.
        val v = GoalCompletionVerifier.verifyCompletion(
            listOf("done", "pending"),
            listOf(check(0)),
        )
        assertFalse(v.allowed)
        assertTrue(v.reason!!.contains("1/2 done"))
    }

    @Test fun `forced acceptance names the failing checks`() {
        val r = GoalCompletionVerifier.forcedAcceptanceReason(
            listOf("done"),
            listOf(check(3)),
        )
        assertTrue(r.contains("build apk"))
        assertTrue(r.contains("exit 3"))
    }

    @Test fun `forced acceptance with passing checks falls back to board text`() {
        val r = GoalCompletionVerifier.forcedAcceptanceReason(listOf("done"), listOf(check(0)))
        assertTrue(r.contains("1/1 done"))
        assertTrue(!r.contains("acceptance checks still failing"))
    }
}
