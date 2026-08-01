package dev.local.notes

import dev.local.notes.data.ChecklistItem
import dev.local.notes.data.Note
import dev.local.notes.data.NoteType
import dev.local.notes.data.Store
import dev.local.notes.data.glyphFor
import dev.local.notes.data.matches
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The format is the contract: these guard the two-app vault, so they are the
 * tests that can never be dropped (PLAN.md ground rule 1).
 */
class VaultTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun store() = Store(tmp.newFolder(), "testdev")

    @Test
    fun `unknown fields survive a round trip`() {
        val src = """
            {"id":"abc","title":"T","content":"body","createdAt":1,"updatedAt":2,
             "deviceId":"d","syncStatus":"SYNCED","noteType":"TEXT","isPinned":true,
             "reminderAt":999,"nested":{"a":[1,2]}}
        """.trimIndent()
        val note = Note.fromJson(Json.parseToJsonElement(src).jsonObject)
        val out = note.toJson()
        assertEquals("999", out["reminderAt"].toString())
        assertEquals("{\"a\":[1,2]}", out["nested"].toString())
    }

    @Test
    fun `unset optional fields are omitted, not null`() {
        val out = Note(id = "x").toJson()
        assertFalse(out.containsKey("color"))
        assertFalse(out.containsKey("trashedAt"))
        assertFalse(out.containsKey("labels"))
    }

    @Test
    fun `an optional field cleared on a loaded note is removed from the JSON`() {
        val src = """{"id":"a","color":"#F28B82","trashedAt":5}"""
        val note = Note.fromJson(Json.parseToJsonElement(src).jsonObject)
        val restored = note.copy(color = null, trashedAt = null).toJson()
        assertFalse(restored.containsKey("color"))
        assertFalse(restored.containsKey("trashedAt"))
    }

    @Test
    fun `markdown mirror keeps colour pin folder archive and labels`() {
        val note = Note(
            id = "id1", title = "Τίτλος", content = "σώμα", createdAt = 0, updatedAt = 0,
            deviceId = "dev", labels = listOf("a", "b"), color = "#F28B82",
            isPinned = true, folderName = "Δουλειά", archivedAt = 1234,
        )
        val md = note.toMarkdown()
        assertTrue(md.contains("labels: [a, b]"))
        assertTrue(md.contains("color: \"#F28B82\""))
        assertTrue(md.contains("pinned: true"))
        assertTrue(md.contains("folder: \"Δουλειά\""))
        assertTrue(md.contains("archived: 1234")) // number, not a boolean
        assertTrue(md.contains("# Τίτλος"))
        assertTrue(md.endsWith("σώμα"))
    }

    @Test
    fun `checklist mirror writes task lines and indents multiline items`() {
        val note = Note(
            id = "c", noteType = NoteType.CHECKLIST,
            checklistItems = listOf(
                ChecklistItem(id = "1", text = "one", isChecked = true, order = 0),
                ChecklistItem(id = "2", text = "two\nmore", order = 1),
            ),
        )
        val body = note.toMarkdown().substringAfter("# \n\n")
        assertEquals("- [x] one\n- [ ] two\n  more", body)
    }

    @Test
    fun `greek titles keep their letters and long titles are capped`() {
        assertEquals("Ιατρικά.md", Note(title = "Ιατρικά").markdownFilename())
        assertEquals("Study.md", Note(title = "📚 Study").markdownFilename())
        val long = Note(title = "α".repeat(500)).markdownFilename()
        assertTrue(long.toByteArray().size <= 203)
        assertEquals("zzz.md", Note(id = "zzz", title = "***").markdownFilename())
    }

    @Test
    fun `checklist sort rewrites order and originalOrder`() {
        val note = Note(
            noteType = NoteType.CHECKLIST,
            checklistItems = listOf(
                ChecklistItem(text = "βήτα", order = 0, originalOrder = 0),
                ChecklistItem(text = "άλφα", order = 1, originalOrder = 1),
            ),
        ).sortChecklist("ALPHABETICAL_ASC")
        val items = note.checklistItems!!
        assertEquals(listOf("άλφα", "βήτα"), items.map { it.text })
        assertEquals(listOf(0, 1), items.map { it.order })
        assertEquals(listOf(0, 1), items.map { it.originalOrder }) // new manual baseline
        assertEquals("ALPHABETICAL_ASC", note.checklistSortOption)
    }

    @Test
    fun `search needs every term and ignores case in greek`() {
        val note = Note(title = "Λίστα", content = "Ψώνια για το σπίτι", labels = listOf("Σπίτι"))
        assertTrue(note.matches("λιστα".replace("λιστα", "Λίστα").lowercase()))
        assertTrue(note.matches("ψώνια σπίτι"))
        assertFalse(note.matches("ψώνια αυτοκίνητο"))
    }

    @Test
    fun `save round-trips through disk and a retitle leaves no stale mirror`() {
        val s = store()
        val note = Note(id = "n1", title = "First", content = "hello")
        s.save(note)
        assertEquals("hello", s.loadAll().single().content)

        s.save(note.copy(title = "Second"))
        val mirrors = s.mirrorDir.listFiles()!!.map { it.name }
        assertEquals(listOf("Second.md"), mirrors)
    }

    @Test
    fun `moving a note relocates it and prunes the emptied folder`() {
        val s = store()
        s.createFolder("Work")
        val note = Note(id = "n2", title = "Task")
        s.save(note)
        val moved = s.moveNote(note, "Work")
        assertEquals("Work", s.loadAll().single().folderName)
        assertEquals(listOf("Work"), s.folders())

        s.moveNote(moved, null)
        assertEquals(emptyList<String>(), s.folders())
        assertEquals(1, s.loadAll().size)
    }

    @Test
    fun `the same id in two folders collapses to the newest, not a crash`() {
        val s = store()
        s.createFolder("A")
        s.createFolder("B")
        // Written straight to disk: this is the state a sync race leaves behind,
        // which save() alone would never produce.
        File(s.notesDir, "A/dup.json").writeText("""{"id":"dup","title":"old","updatedAt":1}""")
        File(s.notesDir, "B/dup.json").writeText("""{"id":"dup","title":"new","updatedAt":2}""")

        val loaded = s.loadAll()
        assertEquals(1, loaded.size)
        assertEquals("new", loaded.single().title)
        assertEquals("B", loaded.single().folderName)
    }

    @Test
    fun `deleting a folder keeps its notes at the top level`() {
        val s = store()
        s.createFolder("Old")
        s.save(Note(id = "n3", title = "Keep me", folderName = "Old"))
        s.deleteFolder("Old")
        assertNull(s.loadAll().single().folderName)
    }

    @Test
    fun `hard delete writes a tombstone so the note cannot come back`() {
        val s = store()
        val note = Note(id = "gone", title = "Bye")
        s.save(note)
        s.delete(note)
        assertTrue(s.loadAll().isEmpty())
        assertEquals(setOf("gone"), s.deletedIds())
        assertTrue(s.mirrorDir.listFiles()!!.isEmpty())
    }

    @Test
    fun `trash sweep respects the retention window and never runs at zero`() {
        val s = store()
        val now = 10_000_000_000L
        val old = Note(id = "old", trashedAt = now - 40L * 86_400_000)
        val recent = Note(id = "recent", trashedAt = now - 1L * 86_400_000)
        s.save(old); s.save(recent)

        s.sweepTrash(0, now)
        assertEquals(2, s.loadAll().size)
        s.sweepTrash(30, now)
        assertEquals(listOf("recent"), s.loadAll().map { it.id })
    }

    @Test
    fun `deleting a tag strips the label but keeps the note`() {
        val s = store()
        s.save(Note(id = "t1", labels = listOf("keep", "drop")))
        s.save(Note(id = "t2", labels = listOf("drop")))
        s.deleteTag("drop")
        val byId = s.loadAll().associateBy { it.id }
        assertEquals(listOf("keep"), byId["t1"]!!.labels)
        assertNull(byId["t2"]!!.labels)
    }

    @Test
    fun `tag counts span archived but not trash`() {
        val s = store()
        val notes = listOf(
            Note(id = "a", labels = listOf("x")),
            Note(id = "b", labels = listOf("x"), archivedAt = 1),
            Note(id = "c", labels = listOf("x"), trashedAt = 1),
        )
        assertEquals(mapOf("x" to 2), s.tagCounts(notes))
    }

    @Test
    fun `a bare IP gets a scheme, and a missing port is named`() {
        val bare = dev.local.notes.data.ServerConfig("192.168.1.14", "u", "p")
        assertEquals("http://192.168.1.14/", bare.base)
        assertTrue(bare.problem()!!.contains("port"))

        val full = dev.local.notes.data.ServerConfig("192.168.1.14:8080", "u", "p")
        assertEquals("http://192.168.1.14:8080/", full.base)
        assertNull(full.problem())

        val typed = dev.local.notes.data.ServerConfig("http://nas.local:9000/", "u", "p")
        assertEquals("http://nas.local:9000/", typed.base)
        assertNull(typed.problem())
    }

    @Test
    fun `glyphFor takes the emoji, else the first letter`() {
        assertEquals("📚", glyphFor("📚 Study"))
        assertEquals("Δ", glyphFor("Δουλειά"))
        assertEquals("W", glyphFor("work"))
        assertEquals("👨‍👩‍👦", glyphFor("👨‍👩‍👦 Family"))
        assertEquals("•", glyphFor("  "))
        // The real vault trails its emoji, which the leading-cluster rule missed.
        assertEquals("🩺", glyphFor("Ιατρικά 🩺"))
        assertEquals("🛍", glyphFor("Ψώνια 🛍️").trimEnd('\uFE0F'))
        assertEquals("❗", glyphFor("Συμαντκό ❗"))
        assertEquals("🚸", glyphFor("Σχολείο🚸"))
        assertEquals("3", glyphFor("3ο Δημοτικό"))
    }
}
