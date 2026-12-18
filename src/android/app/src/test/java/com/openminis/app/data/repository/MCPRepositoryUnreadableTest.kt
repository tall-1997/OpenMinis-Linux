package com.openminis.app.data.repository

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * [T-mcp-unreadable-surfaced] An unreadable servers.json must be REPORTED, not
 * silently rendered as "no servers".
 *
 * The save guard ([T-mcp-empty-load-wipe]) already refused to overwrite a
 * corrupt file — writing the in-memory empty list would delete every server
 * definition including OAuth config. What was missing was any signal to the
 * user: the screen showed an empty list, so re-adding a server looked like the
 * right move and the rejected save had nothing on screen to explain itself.
 *
 * These tests pin the flag itself. The banner is a pure function of it
 * ([com.openminis.app.ui.settings.McpDiskUnreadableBanner]), so once the flag
 * is right the UI follows.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MCPRepositoryUnreadableTest {

    private fun context(): Application = ApplicationProvider.getApplicationContext()

    private fun serversFile(): File =
        File(context().filesDir, "minis-global/mcp-servers/servers.json")

    private fun clean() {
        serversFile().delete()
    }

    @Test
    fun `a corrupt servers file is flagged unreadable and stays flagged`() {
        clean()
        val file = serversFile()
        file.parentFile?.mkdirs()
        file.writeText("{not valid json")

        val repo = MCPRepository(context())
        repo.load()

        assertTrue(
            "corrupt servers.json must be reported, not read as an empty list",
            repo.isDiskUnreadable,
        )
        // The observable form the screen subscribes to must agree.
        assertTrue(repo.diskUnreadable.value)
        assertTrue(repo.servers.value.isEmpty())
        clean()
    }

    @Test
    fun `an empty servers file is a torn write, not an empty config`() {
        clean()
        val file = serversFile()
        file.parentFile?.mkdirs()
        file.writeText("")

        val repo = MCPRepository(context())
        repo.load()

        assertTrue("a blank file must be treated as unreadable", repo.isDiskUnreadable)
        clean()
    }

    @Test
    fun `a missing servers file is a fresh install, not a failure`() {
        clean()

        val repo = MCPRepository(context())
        repo.load()

        assertFalse("no file means nothing to read, not a failure", repo.isDiskUnreadable)
        assertTrue(repo.servers.value.isEmpty())
    }

    @Test
    fun `a valid servers file clears the flag`() {
        clean()
        val file = serversFile()
        file.parentFile?.mkdirs()
        file.writeText("""{"mcpServers":{}}""")

        val repo = MCPRepository(context())
        repo.load()

        assertFalse("a readable file must clear the flag", repo.isDiskUnreadable)
        clean()
    }
}
