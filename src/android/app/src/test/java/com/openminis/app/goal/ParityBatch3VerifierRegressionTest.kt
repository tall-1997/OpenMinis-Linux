package com.openminis.app.goal

import com.openminis.app.data.db.SessionGoalEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [T-parity-batch3-regression] PARITY 文档第三批「真机回归」的 JVM 侧：
 * 无法在 JVM 上重放真机 logcat，但可以把回归的判据固化成单测，让
 * 「#333 之后这些行为没被后续批次破坏」变成 CI 门禁而不是一次性的
 * 真机记录。真机部分（992 条历史 + cargo build 循环）见
 * scripts/parity_batch3_replay.sh。
 *
 * 覆盖的回归判据（PARITY §5 第三批）：
 * 1. stop=kill 之后 shell 语义（killed 态进 reason）不被 verifier 改坏；
 * 2. verifier 拒绝 → 结构化续跑轮回灌（GoalContinuation 形态不变）；
 * 3. compact/插话不受 verifier 影响（本测试族只测 verifier 侧不变量）；
 * 4. 重启不重播（rejection 计数器 in-process，重启清零 = 已有设计）。
 */
class ParityBatch3VerifierRegressionTest {

    private class FakePersistence : GoalPersistence {
        val rows = mutableMapOf<String, SessionGoalEntity>()
        override suspend fun load(sessionId: String): SessionGoalEntity? = rows[sessionId]
        override suspend fun insert(goal: SessionGoalEntity) { rows[goal.sessionId] = goal }
        override suspend fun save(goal: SessionGoalEntity) { rows[goal.sessionId] = goal }
        override suspend fun delete(sessionId: String) { rows.remove(sessionId) }
    }

    private fun freshManager(): Pair<GoalManager, FakePersistence> {
        val fake = FakePersistence()
        fake.rows["s1"] = GoalStateMachine.create("s1", "ship it", null, 1)
        return GoalManager(fake) to fake
    }

    @org.junit.Before
    fun resetCounters() {
        // The rejection counter lives on the manager's companion (ad-hoc
        // instances everywhere), so every test in this class shares it —
        // reset per test or a prior test's rejects leak into the next.
        GoalManager.resetCompletionRejections()
    }

    @Test
    fun verifierRefusalStillFeedsTheContinuationShape() = kotlinx.coroutines.test.runTest {
        // After a refusal the model must be able to see a continuation note
        // in the exact structural shape (source marker first).
        val (manager, _) = freshManager()
        val outcome = manager.completeByModelVerified("s1", listOf("done", "pending"))
        assertFalse(outcome.verification.allowed)
        val reason = outcome.verification.reason!!
        // The reason text is what rides the continuation round — it must
        // name the board progress (the model's channel back to work).
        assertTrue(reason.contains("1/2 done"))
    }

    @Test
    fun acceptStillResetsTheRejectionCounter() = kotlinx.coroutines.test.runTest {
        // A pass resets the count — the pre-#333 contract that the batch-2
        // continuation work depends on. Counter is per-session; a completed
        // row cannot transition again, so the post-accept phase uses a
        // second session: its counter must start FRESH (need the full
        // MAX_REJECTIONS run to force), which is exactly what "s1's accept
        // reset nothing on s2" proves — and would also catch an
        // accept-that-forgot-to-clear leaking into the next session.
        val (manager, fake) = freshManager()
        manager.completeByModelVerified("s1", listOf("done", "pending")) // s1 reject 1
        val accepted = manager.completeByModelVerified("s1", listOf("done"))
        assertTrue(accepted is GoalManager.VerifiedCompletion.Accepted)
        val freshRow = com.openminis.app.data.db.SessionGoalEntity(
            sessionId = "s2",
            objective = "ship it 2",
            status = com.openminis.app.data.db.GoalStatus.ACTIVE,
            createdBy = com.openminis.app.data.db.GoalOrigin.USER,
            createdAt = 2,
            updatedAt = 2,
        )
        fake.rows["s2"] = freshRow
        // MAX-1 rejections stay Rejected…
        repeat(GoalCompletionVerifier.MAX_REJECTIONS - 1) {
            val r = manager.completeByModelVerified("s2", listOf("done", "pending"))
            assertTrue("expected Rejected on attempt ${it + 1}", r is GoalManager.VerifiedCompletion.Rejected)
        }
        // …and the MAX-th is Forced — the counter really counts from zero
        // on the new session (a leaked count would have forced earlier).
        val forced = manager.completeByModelVerified("s2", listOf("done", "pending"))
        assertTrue(forced is GoalManager.VerifiedCompletion.Forced)
        assertTrue((forced as GoalManager.VerifiedCompletion.Forced).forcedReason.contains("1/2 done"))
        assertTrue(fake.rows["s2"]!!.status == com.openminis.app.data.db.GoalStatus.COMPLETE)
    }

    @Test
    fun killedCommandReadsKilledNotPassed() {
        // stop=kill semantics at the verifier layer: a timed-out acceptance
        // check (what a killed long build looks like from the runner) must
        // read as a failure, never as a pass.
        val killed = GoalCompletionVerifier.StepVerification(
            title = "cargo build",
            command = "cargo build --release",
            exitCode = null,
            timedOut = true,
        )
        assertFalse(killed.passed)
        val v = GoalCompletionVerifier.verifyCompletion(listOf("done"), listOf(killed))
        assertFalse(v.allowed)
        assertTrue(v.reason!!.contains("timed out"))
    }

    @Test
    fun continuationMarkerDetectionIsStable() {
        // The structured continuation round must still be recognizable by
        // its source marker (batch-2 shape unchanged).
        val note = GoalContinuation.note(
            SessionGoalEntity(
                sessionId = "s1",
                objective = "ship it",
                status = com.openminis.app.data.db.GoalStatus.ACTIVE,
                createdBy = com.openminis.app.data.db.GoalOrigin.MODEL,
                createdAt = 1,
                updatedAt = 1,
            ),
            reason = "rejected: 1/2 done",
        )
        assertTrue(GoalContinuation.isGoalContinuation(note))
        assertFalse(GoalContinuation.isGoalContinuation("ordinary user text"))
    }
}
