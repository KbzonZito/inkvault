package dev.martinvergara.pizarra.editor

import dev.martinvergara.pizarra.excalidraw.DrawingDocument
import dev.martinvergara.pizarra.scene.Element
import dev.martinvergara.pizarra.scene.ElementType
import dev.martinvergara.pizarra.scene.Scene
import dev.martinvergara.pizarra.scene.Vec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnePointOFeaturesTest {
    private val metrics = object : TextMetrics {
        override fun width(line: String, fontFamily: Int, fontSize: Double) = line.length * fontSize * 0.5
    }

    private fun rect(id: String, x: Double, y: Double) =
        Element(id = id, type = ElementType.RECTANGLE, x = x, y = y, width = 100.0, height = 60.0)

    @Test fun embeddedFilesAndLinksSurviveARoundTrip() {
        val scene = Scene(elements = listOf(rect("a", 0.0, 0.0).copy(link = "[[Project notes]]")))
        val doc = DrawingDocument.newDocument(scene).withEmbeddedFile("abc123", "Assets/Pasted Image 20261218.png")
        val back = DrawingDocument.parse(doc.serialize())
        assertEquals("Assets/Pasted Image 20261218.png", back.embeddedFiles["abc123"])
        assertEquals("[[Project notes]]", back.scene.elements.single().link)
        // A second file goes under the same heading
        val twice = DrawingDocument.parse(back.withEmbeddedFile("def456", "b.png").serialize())
        assertEquals(2, twice.embeddedFiles.size)
        assertEquals(1, Regex("## Embedded Files").findAll(twice.serialize()).count())
    }

    @Test fun groupLockAndUnlock() {
        val state = EditorState(Scene(elements = listOf(rect("a", 0.0, 0.0), rect("b", 200.0, 0.0))), metrics)
        state.selection = setOf("a", "b")
        state.group()
        assertTrue(state.selectionIsGroup)
        val gid = state.scene.byId("a")!!.groupIds.single()
        assertEquals(gid, state.scene.byId("b")!!.groupIds.single())
        state.toggleLock()
        assertTrue(state.hasLocked && state.selectionLocked)
        state.unlockAll()
        assertFalse(state.hasLocked)
        state.selection = setOf("a", "b")
        state.ungroup()
        assertTrue(state.scene.byId("a")!!.groupIds.isEmpty())
    }

    @Test fun flipMirrorsWithinTheSelection() {
        val line = Element(id = "l", type = ElementType.LINE, x = 0.0, y = 0.0, width = 100.0, height = 50.0, points = listOf(Vec(0.0, 0.0), Vec(100.0, 50.0)))
        val state = EditorState(Scene(elements = listOf(line)), metrics)
        state.selection = setOf("l")
        state.flip(horizontal = true)
        val flipped = state.scene.byId("l")!!
        val abs = flipped.points.map { Vec(flipped.x + it.x, flipped.y + it.y) }
        assertEquals(100.0, abs.first().x, 0.01)
        assertEquals(0.0, abs.last().x, 0.01)
        assertEquals(50.0, abs.last().y, 0.01)
    }

    @Test fun undoHistoryCanBeRestored() {
        val state = EditorState(Scene(elements = listOf(rect("a", 0.0, 0.0))), metrics)
        state.selection = setOf("a")
        state.deleteSelection()
        val history = state.history()
        val reopened = EditorState(state.scene, metrics)
        reopened.restoreHistory(history)
        assertTrue(reopened.canUndo)
        reopened.undo()
        assertFalse(reopened.scene.byId("a")!!.isDeleted)
    }

    @Test fun linkCanBeSetAndCleared() {
        val state = EditorState(Scene(elements = listOf(rect("a", 0.0, 0.0))), metrics)
        state.selection = setOf("a")
        state.setLink("example.com")
        assertEquals("example.com", state.selectionLink)
        state.setLink(null)
        assertNull(state.selectionLink)
    }
}
