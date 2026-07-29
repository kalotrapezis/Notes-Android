package dev.dettmer.simplenotes.ui.main.components

import org.junit.Assert.assertEquals
import org.junit.Test

class SidebarIconTest {

    @Test
    fun `leading emoji becomes the glyph`() {
        assertEquals("📚", glyphFor("📚 Study"))
        assertEquals("📚", glyphFor("📚Study"))
    }

    @Test
    fun `zwj sequence is kept whole`() {
        assertEquals("👨‍👩‍👦", glyphFor("👨‍👩‍👦 Family"))
    }

    @Test
    fun `skin tone modifier is kept whole`() {
        assertEquals("👍🏽", glyphFor("👍🏽 Done"))
    }

    @Test
    fun `variation selector is kept whole`() {
        assertEquals("❤️", glyphFor("❤️ Loved"))
    }

    @Test
    fun `greek name keeps the greek letter`() {
        assertEquals("Δ", glyphFor("Δουλειά"))
    }

    @Test
    fun `latin name uses an uppercase first letter`() {
        assertEquals("W", glyphFor("work"))
        assertEquals("W", glyphFor("  work  "))
    }

    @Test
    fun `blank name falls back to a bullet`() {
        assertEquals("•", glyphFor(""))
        assertEquals("•", glyphFor("   "))
    }
}
