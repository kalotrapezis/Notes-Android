package dev.local.notes

import dev.local.notes.data.ServerConfig
import dev.local.notes.data.Store
import dev.local.notes.data.WebDavSync
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * An unreachable server must fail fast — the pen animation sits on screen for
 * exactly as long as this takes. 192.0.2.1 is RFC 5737 TEST-NET: it routes
 * nowhere, so this exercises the connect timeout rather than a refusal.
 */
class SyncTimeoutTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `an unreachable address gives up in seconds, not minutes`() {
        val store = Store(tmp.newFolder(), "test")
        val sync = WebDavSync(store, ServerConfig("192.0.2.1:8080", "u", "p"))

        val started = System.currentTimeMillis()
        val error = sync.test()
        val elapsed = System.currentTimeMillis() - started

        assertNotNull("an address that routes nowhere must report an error", error)
        assertTrue("gave up only after ${elapsed}ms", elapsed < 6_000)
    }

    @Test
    fun `a missing port is refused before any connection is attempted`() {
        val store = Store(tmp.newFolder(), "test")
        val started = System.currentTimeMillis()
        val error = WebDavSync(store, ServerConfig("192.0.2.1", "u", "p")).test()
        assertTrue(error!!.contains("port"))
        assertTrue(System.currentTimeMillis() - started < 500)
    }
}
