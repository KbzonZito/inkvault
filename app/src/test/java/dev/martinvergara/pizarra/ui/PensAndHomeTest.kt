package dev.martinvergara.pizarra.ui

import dev.martinvergara.pizarra.editor.EditorState
import dev.martinvergara.pizarra.editor.PenKind
import dev.martinvergara.pizarra.editor.Style
import dev.martinvergara.pizarra.editor.TextMetrics
import dev.martinvergara.pizarra.editor.Tool
import dev.martinvergara.pizarra.editor.ToolMemory
import dev.martinvergara.pizarra.scene.Scene
import dev.martinvergara.pizarra.settings.GallerySort
import dev.martinvergara.pizarra.storage.DrawingRef
import dev.martinvergara.pizarra.ui.dock.movedIndex
import dev.martinvergara.pizarra.ui.home.sortDrawings
import org.junit.Assert.assertEquals
import org.junit.Test

class PensAndHomeTest {
    private val metrics = object : TextMetrics {
        override fun width(line: String, fontFamily: Int, fontSize: Double) = line.length * fontSize * 0.5
    }

    private fun state() = EditorState(Scene(), metrics)

    /** Moving a pen must never swap the one in the hand for another. */
    @Test fun thePenInTheHandIsFollowedWhenPensMove() {
        val pens = listOf("a", "b", "c", "d")
        for (from in pens.indices) for (to in pens.indices) for (held in pens.indices) {
            val moved = pens.toMutableList().apply { add(to, removeAt(from)) }
            assertEquals("$from→$to, holding $held", pens[held], moved[movedIndex(held, from, to)])
        }
    }

    @Test fun changingTheKindKeepsTheColorAndAUsefulWidth() {
        val s = state()
        s.penKind = PenKind.Pen
        s.currentPenStyle = s.currentPenStyle.copy(strokeColor = "#e03131", strokeWidth = 4.0)
        s.changePenKind(PenKind.Pencil)
        assertEquals("#e03131", s.currentPenStyle.strokeColor)
        assertEquals(4.0, s.currentPenStyle.strokeWidth, 0.0)
        s.changePenKind(PenKind.Highlighter)
        assertEquals("#e03131", s.currentPenStyle.strokeColor)
        assertEquals(Style.highlighter.strokeWidth, s.currentPenStyle.strokeWidth, 0.0)
        s.changePenKind(PenKind.Pen)
        assertEquals(Style.pen.strokeWidth, s.currentPenStyle.strokeWidth, 0.0)
    }

    @Test fun pencilAndLastShapeAreRemembered() {
        val s = state()
        s.tool = Tool.Pen
        s.penKind = PenKind.Pencil
        s.penIndex = 3
        s.shapeTool = Tool.Arrow
        s.currentPenStyle = s.currentPenStyle.copy(strokeColor = "#2f9e44")
        val back = state()
        ToolMemory.decode(ToolMemory.of(s).encode())!!.applyTo(back)
        assertEquals(PenKind.Pencil, back.penKind)
        assertEquals(3, back.penIndex)
        assertEquals(Tool.Arrow, back.shapeTool)
        assertEquals("#2f9e44", back.currentPenStyle.strokeColor)
    }

    @Test fun galleryOrders() {
        val a = DrawingRef("a", "Zebra", "", 30)
        val b = DrawingRef("b", "apple", "", 20)
        val c = DrawingRef("c", "Mango", "", 10)
        val all = listOf(b, c, a)
        fun names(sort: GallerySort) = sortDrawings(all, sort, listOf("c")).map { it.uri }
        assertEquals(listOf("a", "b", "c"), names(GallerySort.Recent))
        assertEquals(listOf("c", "b", "a"), names(GallerySort.Oldest))
        assertEquals(listOf("b", "c", "a"), names(GallerySort.Name))
        assertEquals(listOf("c", "a", "b"), names(GallerySort.Opened))
    }
}
