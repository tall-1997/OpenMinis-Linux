package com.openminis.app.tools

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.openminis.app.data.db.GoalOrigin
import com.openminis.app.data.db.GoalStatus
import com.openminis.app.data.db.SessionGoalEntity
import com.openminis.app.goal.GoalManager
import com.openminis.app.goal.GoalPersistence
import com.openminis.app.sandbox.ExecutionCoordinator
import com.openminis.app.sandbox.SessionWorkspace
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * [T-goal-verifier-unreadable-board] An unreadable plan board must not be
 * mistaken for an EMPTY one.
 *
 * [AgentPlanStore.loadLocked] deliberately throws on a corrupt/unreadable file
 * ([T-plan-store-silent-loss]: a board that decoded to an empty list got
 * overwritten by the next add()). `GoalTool.planStatuses` used to swallow that
 * throw with `runCatching {}.getOrDefault(emptyList())`, which made a broken
 * gate read as "no board to verify" — the verifier then accepted the
 * completion on the model's word alone. The completion gate exists precisely
 * to stop a model from declaring victory; a board it cannot read must fail the
 * call, not pass it.
 *
 * These tests drive the REAL file path through a Robolectric Context, because
 * that is the only way loadLocked reaches the read/throw branch: a `memory`
 * cache MISS for the session plus an existing file holding garbage. No store
 * call may touch the corrupt session before the completion attempt, or the
 * cache would hide the file.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class GoalVerifierUnreadableBoardTest {

    /** Never touched through the store, so its first read goes to disk. */
    private val corruptSid = "sess-corrupt-board"

    /** Used only through store APIs (memory/hot path), never as a corrupt file. */
    private val cleanSid = "sess-clean-board"

    private class FakePersistence : GoalPersistence {
        val rows = mutableMapOf<String, SessionGoalEntity>()
        override suspend fun load(sessionId: String): SessionGoalEntity? = rows[sessionId]
        override suspend fun insert(goal: SessionGoalEntity) {
            rows[goal.sessionId] = goal
        }

        override suspend fun save(goal: SessionGoalEntity) {
            rows[goal.sessionId] = goal
        }

        override suspend fun delete(sessionId: String) {
            rows.remove(sessionId)
        }
    }

    private fun context(): Application = ApplicationProvider.getApplicationContext()

    /**
     * The exact file AgentPlanStore resolves for [sid]. Mirrors
     * AgentPlanTool.file(): key(sessionId) THEN the lane-aware
     * ExecutionCoordinator.ownerSessionId — [SessionWorkspace.ownerSessionId]
     * strips a "subagent:" prefix instead and resolves a different path.
     */
    private fun boardFile(sid: String): File {
        val owner = ExecutionCoordinator.ownerSessionId(sid)
        return File(File(SessionWorkspace.base(context().filesDir, owner), "agent-plan"), "plans.json")
    }

    private fun managerWithActiveGoal(sid: String): Pair<GoalManager, FakePersistence> {
        val fake = FakePersistence()
        fake.rows[sid] = SessionGoalEntity(
            sessionId = sid,
            objective = "ship the verifier fix",
            status = GoalStatus.ACTIVE,
            createdAt = 1L,
            updatedAt = 1L,
            createdBy = GoalOrigin.MODEL,
        )
        return GoalManager(fake) to fake
    }

    @After
    fun cleanBoards() {
        AgentPlanStore.clear(cleanSid, context())
        boardFile(corruptSid).delete()
    }

    @Test
    fun `a corrupt board fails op=complete instead of accepting it`() = runTest {
        val (manager, fake) = managerWithActiveGoal(corruptSid)

        // Write garbage straight to disk. Do NOT call any AgentPlanStore API for
        // corruptSid first: that would populate --memory-- and the corrupt file
        // would never be read.
        val file = boardFile(corruptSid)
        file.parentFile?.mkdirs()
        file.writeText("{not a plan board")

        val result = GoalTool.execute("""{"op":"complete"}""", corruptSid, manager, context())

        assertFalse("an unreadable board must not verify a completion", result.success)
        // The Goal row must be untouched: it stays ACTIVE, not COMPLETE.
        assertEquals(GoalStatus.ACTIVE, fake.rows.getValue(corruptSid).status)
    }

    @Test
    fun `a readable all-done board still accepts the completion`() = runTest {
        val (manager, fake) = managerWithActiveGoal(cleanSid)

        AgentPlanStore.clear(cleanSid, context())
        AgentPlanStore.add(cleanSid, context(), "step one", status = "pending")
        AgentPlanStore.add(cleanSid, context(), "step two", status = "pending")
        AgentPlanStore.list(cleanSid, context()).forEach {
            AgentPlanStore.update(cleanSid, context(), it.id, status = "done")
        }

        val result = GoalTool.execute("""{"op":"complete"}""", cleanSid, manager, context())

        assertTrue(result.output, result.success)
        assertEquals(GoalStatus.COMPLETE, fake.rows.getValue(cleanSid).status)
    }

    @Test
    fun `a readable board with a pending step still rejects the completion`() = runTest {
        val (manager, fake) = managerWithActiveGoal(cleanSid)

        AgentPlanStore.clear(cleanSid, context())
        AgentPlanStore.add(cleanSid, context(), "step one", status = "done")
        AgentPlanStore.add(cleanSid, context(), "step two", status = "pending")

        val result = GoalTool.execute("""{"op":"complete"}""", cleanSid, manager, context())

        assertFalse(result.success)
        assertEquals(GoalStatus.ACTIVE, fake.rows.getValue(cleanSid).status)
    }
}
