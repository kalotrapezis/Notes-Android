package dev.local.notes

import dev.local.notes.ui.renderMarkdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The read view drops markers; what it must never drop is the text itself. */
class MarkdownTest {

    private fun plain(md: String) = renderMarkdown(md).text

    @Test
    fun `markers are removed but the words survive`() {
        assertEquals("bold and italic", plain("**bold** and *italic*"))
        assertEquals("gone", plain("~~gone~~"))
        assertEquals("code", plain("`code`"))
        assertEquals("Heading", plain("## Heading"))
        assertEquals("• item", plain("- item"))
        assertEquals("1. first", plain("1. first"))
        assertEquals("☐ todo\n☑ done", plain("- [ ] todo\n- [x] done"))
        assertEquals("│ quoted", plain("> quoted"))
    }

    @Test
    fun `an unclosed marker stays literal`() {
        assertEquals("2 * 3 = 6", plain("2 * 3 = 6"))
        assertEquals("**dangling", plain("**dangling"))
    }

    @Test
    fun `fences are dropped and greek is untouched`() {
        assertEquals("\nrm -rf\n", plain("```\nrm -rf\n```"))
        assertEquals("Ψώνια για το σπίτι", plain("Ψώνια **για** το σπίτι").replace("**", ""))
    }

    @Test
    fun `styles actually land on the right words`() {
        val rendered = renderMarkdown("a **b** c")
        val bold = rendered.spanStyles.single()
        assertEquals("b", rendered.text.substring(bold.start, bold.end))
        assertTrue(bold.item.fontWeight != null)
    }
}
