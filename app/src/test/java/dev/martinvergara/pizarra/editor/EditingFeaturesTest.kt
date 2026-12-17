package dev.martinvergara.pizarra.editor

import dev.martinvergara.pizarra.scene.Element
import dev.martinvergara.pizarra.scene.ElementType
import dev.martinvergara.pizarra.scene.Scene
import dev.martinvergara.pizarra.scene.Vec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class EditingFeaturesTest {
    private val metrics = object : TextMetrics {
        override fun width(line: String, fontFamily: Int, fontSize: Double) = line.length * fontSize * 0.5
    }

    private fun jitter(points: List<Vec>, amount: Double, seed: Int = 1): List<Vec> {
        val r = Random(seed)
        return points.map { Vec(it.x + (r.nextDouble() - 0.5) * amount, it.y + (r.nextDouble() - 0.5) * amount) }
    }

    private fun segment(a: Vec, b: Vec, n: Int = 20) = (0 until n).map { i -> val t = i / n.toDouble(); Vec(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t) }

    @Test fun recognizesLine() {
        val r = ShapeRecognizer.recognize(jitter(segment(Vec(0.0, 0.0), Vec(300.0, 120.0)) + Vec(300.0, 120.0), 4.0))
        assertTrue(r is ShapeRecognizer.Line && !r.arrow)
    }

    @Test fun recognizesArrow() {
        val shaft = segment(Vec(0.0, 0.0), Vec(300.0, 0.0))
        val head = segment(Vec(300.0, 0.0), Vec(260.0, -30.0), 6) + segment(Vec(260.0, -30.0), Vec(300.0, 0.0), 6) + segment(Vec(300.0, 0.0), Vec(260.0, 30.0), 6) + Vec(260.0, 30.0)
        val r = ShapeRecognizer.recognize(jitter(shaft + head, 3.0))
        assertTrue("got $r", r is ShapeRecognizer.Line && r.arrow)
    }

    @Test fun recognizesRectangle() {
        val c = listOf(Vec(0.0, 0.0), Vec(200.0, 0.0), Vec(200.0, 120.0), Vec(0.0, 120.0))
        val pts = (0 until 4).flatMap { segment(c[it], c[(it + 1) % 4]) } + Vec(2.0, 3.0)
        val r = ShapeRecognizer.recognize(jitter(pts, 6.0))
        assertEquals(ShapeKind.Rectangle, (r as ShapeRecognizer.Closed).kind)
    }

    @Test fun recognizesEllipse() {
        val pts = (0..80).map { i -> val a = 2 * PI * i / 80; Vec(100 + 120 * cos(a), 60 + 70 * sin(a)) }
        val r = ShapeRecognizer.recognize(jitter(pts, 6.0))
        assertEquals(ShapeKind.Ellipse, (r as ShapeRecognizer.Closed).kind)
    }

    @Test fun recognizesDiamond() {
        val c = listOf(Vec(100.0, 0.0), Vec(200.0, 80.0), Vec(100.0, 160.0), Vec(0.0, 80.0))
        val pts = (0 until 4).flatMap { segment(c[it], c[(it + 1) % 4]) } + c[0]
        val r = ShapeRecognizer.recognize(jitter(pts, 5.0))
        assertEquals(ShapeKind.Diamond, (r as ShapeRecognizer.Closed).kind)
    }

    @Test fun ignoresScribbles() {
        val r = Random(7)
        val pts = (0 until 60).map { Vec(r.nextDouble() * 200, r.nextDouble() * 200) }
        assertNull(ShapeRecognizer.recognize(pts))
        // An open curve (a "C") is not a closed shape
        val arc = (0..40).map { i -> val a = PI * 0.25 + 1.5 * PI * i / 40; Vec(100 * cos(a), 100 * sin(a)) }
        assertNull(ShapeRecognizer.recognize(arc))
    }

    private fun stroke(points: List<Vec>) = Element(
        id = "stroke1", type = ElementType.FREEDRAW, x = points[0].x, y = points[0].y,
        points = points.map { Vec(it.x - points[0].x, it.y - points[0].y) }, strokeWidth = 1.0,
        pressures = points.map { 0.5f },
    )

    @Test fun partialEraseSplitsStroke() {
        val state = EditorState(Scene(), metrics)
        val e = stroke(segment(Vec(0.0, 0.0), Vec(200.0, 0.0), 40) + Vec(200.0, 0.0))
        val pieces = state.eraseFromFreedraw(e, listOf(Vec(100.0, -30.0), Vec(100.0, 30.0)), 8.0)!!
        assertEquals(2, pieces.size)
        assertEquals("stroke1", pieces[0].id)
        assertNotEquals("stroke1", pieces[1].id)
        assertTrue(pieces[0].x + pieces[0].width < 100)
        assertTrue(pieces[1].x > 100)
        assertEquals(pieces[1].points.size, pieces[1].pressures.size)
        // The cut ends thin out; the original ends keep their pressure
        assertTrue(pieces[0].pressures.last() < 0.2f)
        assertEquals(0.5f, pieces[0].pressures.first(), 0.001f)
        assertTrue(pieces[1].pressures.first() < 0.2f)
        // A path that misses leaves the stroke alone
        assertNull(state.eraseFromFreedraw(e, listOf(Vec(0.0, 100.0), Vec(200.0, 100.0)), 8.0))
        // Crossing between two far-apart points still cuts
        val sparse = stroke(listOf(Vec(0.0, 0.0), Vec(100.0, 0.0), Vec(200.0, 0.0), Vec(300.0, 0.0)))
        assertEquals(2, state.eraseFromFreedraw(sparse, listOf(Vec(150.0, -20.0), Vec(150.0, 20.0)), 4.0)!!.size)
    }

    @Test fun copyAndPasteKeepsLinks() {
        val rect = Element(id = "r1", type = ElementType.RECTANGLE, x = 0.0, y = 0.0, width = 100.0, height = 60.0,
            boundElements = listOf(dev.martinvergara.pizarra.scene.BoundElement("t1", "text")))
        val text = Element(id = "t1", type = ElementType.TEXT, x = 30.0, y = 20.0, width = 40.0, height = 20.0, text = "hi", originalText = "hi", containerId = "r1")
        val state = EditorState(Scene(elements = listOf(rect, text)), metrics)
        state.selection = setOf("r1")
        val json = state.selectionAsClipboard()!!
        assertTrue(json.contains("excalidraw/clipboard"))
        assertTrue(state.paste(json, Vec(500.0, 500.0)))
        val visible = state.scene.elements.filter { !it.isDeleted }
        assertEquals(4, visible.size)
        val newRect = visible.first { it.type == ElementType.RECTANGLE && it.id != "r1" }
        val newText = visible.first { it.type == ElementType.TEXT && it.id != "t1" }
        assertEquals(newRect.id, newText.containerId)
        assertEquals(newText.id, newRect.boundElements!!.single().id)
        assertEquals(500.0, newRect.x + 50, 0.001)
        assertEquals(setOf(newRect.id), state.selection)
        // Plain text becomes a text element
        assertTrue(state.paste("Hello", Vec(0.0, 0.0)))
        assertEquals("Hello", state.scene.elements.last().text)
        state.undo()
        assertEquals(4, state.scene.elements.size)
    }
}
