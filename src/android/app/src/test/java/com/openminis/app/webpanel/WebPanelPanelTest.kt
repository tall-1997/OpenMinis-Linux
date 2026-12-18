package com.openminis.app.webpanel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [T-web-readonly-panel] The pairing-code gate and request-shaping pure
 * logic. The socket server itself needs an Android runtime; these tests
 * pin the SECURITY-critical decisions: loopback free, LAN needs the exact
 * code, constant-time compare (no early length exit beyond the type
 * itself), and no code configured = no LAN access at all.
 */
class WebPanelPanelTest {

    @Test fun `loopback is always authorized`() {
        assertTrue(WebPanelServer.isAuthorized(isLoopback = true, provided = null, expected = ""))
    }

    @Test fun `lan with no configured code is always rejected`() {
        // No code = the panel was never enabled; nothing gets in.
        assertFalse(WebPanelServer.isAuthorized(isLoopback = false, provided = null, expected = ""))
        assertFalse(WebPanelServer.isAuthorized(isLoopback = false, provided = "123456", expected = ""))
    }

    @Test fun `lan requires the exact code`() {
        assertFalse(WebPanelServer.isAuthorized(isLoopback = false, provided = null, expected = "123456"))
        assertFalse(WebPanelServer.isAuthorized(isLoopback = false, provided = "123455", expected = "123456"))
        assertFalse(WebPanelServer.isAuthorized(isLoopback = false, provided = "1234567", expected = "123456"))
        assertFalse(WebPanelServer.isAuthorized(isLoopback = false, provided = "12345", expected = "123456"))
        assertTrue(WebPanelServer.isAuthorized(isLoopback = false, provided = "123456", expected = "123456"))
    }

    @Test fun `wrong-length code is rejected without leaking`() {
        // Timing discipline lives in the implementation (no data-dependent
        // early exit inside the compare); the observable contract here is
        // just the verdict.
        val codes = listOf("", "1", "12345", "1234567", "abcdef")
        for (c in codes) {
            assertFalse(WebPanelServer.isAuthorized(isLoopback = false, provided = c, expected = "654321"))
        }
    }

    @Test fun `default port does not collide with debug rpc`() {
        // 5322 is the debug JSON-RPC surface; the panel must not share it.
        assertEquals(5380, WebPanelServer.DEFAULT_PORT)
        assertTrue(WebPanelServer.DEFAULT_PORT != 5322)
    }
}
