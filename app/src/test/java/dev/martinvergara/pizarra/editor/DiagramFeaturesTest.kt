package dev.martinvergara.pizarra.editor

import dev.martinvergara.pizarra.scene.Element
import dev.martinvergara.pizarra.scene.ElementType
import dev.martinvergara.pizarra.scene.Scene
import dev.martinvergara.pizarra.scene.Vec
import dev.martinvergara.pizarra.scene.touchesLasso
import dev.martinvergara.pizarra.scene.insideLasso
import kotlinx.serialization.json.JsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DiagramFeaturesTest {
    private val metrics = object : TextMetrics {
        override fun width(line: String, fontFamily: Int, fontSize: Double) = line.length * fontSize * 0.5
    }

    private fun rect(id: String, x: Double, y: Double, w: Double = 100.0, h: Double = 60.0) =
        Element(id = id, type = ElementType.RECTANGLE, x = x, y = y, width = w, height = h)

    private fun orthogonal(pts: List<Vec>) = pts.zipWithNext().all { (a, b) -> abs(a.x - b.x) < 1e-6 || abs(a.y - b.y) < 1e-6 }

    @Test fun elbowRouteLeavesFacingSides() {
        val state = EditorState(Scene(), metrics)
        val a = rect("a", 0.0, 0.0)
        val b = rect("b", 300.0, 200.0)
        val route = state.elbowRoute(a.center(), b.center(), a, b)
        assertTrue("route $route", orthogonal(route))
        assertEquals(104.0, route.first().x, 1e-6) // right side of a, plus the gap
        assertEquals(30.0, route.first().y, 1e-6)
        assertEquals(296.0, route.last().x, 1e-6) // left side of b
        assertEquals(4, route.size)
    }

    @Test fun elbowRouteStraightWhenAligned() {
        val state = EditorState(Scene(), metrics)
        val a = rect("a", 0.0, 0.0)
        val b = rect("b", 300.0, 0.0)
        assertEquals(2, state.elbowRoute(a.center(), b.center(), a, b).size)
    }

    @Test fun elbowArrowFollowsShapeAndRecordsFixedPoint() {
        val a = rect("a", 0.0, 0.0)
        val b = rect("b", 300.0, 200.0)
        val arrow = Element(id = "x", type = ElementType.ARROW, x = 0.0, y = 0.0, points = listOf(Vec(0.0, 0.0), Vec(10.0, 10.0)), elbowed = true)
        val state = EditorState(Scene(elements = listOf(a, b, arrow)), metrics)
        var els = state.rerouteElbows(state.bind(state.scene.elements, "x", "a", "b"), setOf("x"))
        state.setElements(els)
        val bound = state.scene.byId("x")!!
        assertTrue(bound.startBinding!!.raw["fixedPoint"] is JsonArray)
        state.moveFrom(state.scene.elements, setOf("b"), 0.0, 300.0)
        val moved = state.scene.byId("x")!!
        val abs = moved.points.map { Vec(moved.x + it.x, moved.y + it.y) }
        assertTrue(orthogonal(abs))
        assertEquals(500.0 - 4.0, abs.last().y, 1e-6) // enters b from its top now
    }

    @Test fun arrowLabelStaysInTheMiddle() {
        val arrow = Element(id = "x", type = ElementType.ARROW, x = 0.0, y = 0.0, points = listOf(Vec(0.0, 0.0), Vec(200.0, 0.0)))
        val label = Element(id = "t", type = ElementType.TEXT, text = "go", originalText = "go", width = 20.0, height = 25.0, containerId = "x")
        val state = EditorState(Scene(elements = listOf(arrow, label)), metrics)
        state.setElements(state.scene.elements)
        assertEquals(90.0, state.scene.byId("t")!!.x, 1e-6)
        state.moveFrom(state.scene.elements, setOf("x"), 0.0, 50.0)
        val t = state.scene.byId("t")!!
        assertEquals(90.0, t.x, 1e-6)
        assertEquals(50.0 - 12.5, t.y, 1e-6)
    }

    @Test fun alignsAndSpreads() {
        val state = EditorState(Scene(elements = listOf(rect("a", 0.0, 0.0), rect("b", 50.0, 100.0), rect("c", 400.0, 30.0))), metrics)
        state.selection = setOf("a", "b", "c")
        state.align(EditorState.Align.Left)
        assertTrue(state.scene.elements.all { it.x == 0.0 })
        state.align(EditorState.Align.Top)
        assertTrue(state.scene.elements.all { it.y == 0.0 })

        val spread = EditorState(Scene(elements = listOf(rect("a", 0.0, 0.0), rect("b", 120.0, 0.0), rect("c", 500.0, 0.0))), metrics)
        spread.selection = setOf("a", "b", "c")
        spread.align(EditorState.Align.SpreadH)
        assertEquals(250.0, spread.scene.byId("b")!!.x, 1e-6) // equal 150 gaps
    }

    @Test fun recognizesTriangle() {
        fun seg(a: Vec, b: Vec, n: Int = 20) = (0 until n).map { i -> val t = i / n.toDouble(); Vec(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t) }
        val a = Vec(0.0, 200.0); val b = Vec(120.0, 0.0); val c = Vec(240.0, 200.0)
        val r = ShapeRecognizer.recognize(seg(a, b) + seg(b, c) + seg(c, a) + a)
        assertTrue("got $r", r is ShapeRecognizer.Polygon && r.corners.size == 3)
    }

    @Test fun touchLassoPicksPartlyCovered() {
        val e = rect("a", 0.0, 0.0)
        val lasso = listOf(Vec(-20.0, -20.0), Vec(40.0, -20.0), Vec(40.0, 80.0), Vec(-20.0, 80.0))
        assertFalse(insideLasso(e, lasso))
        assertTrue(touchesLasso(e, lasso, 2.0))
        assertFalse(touchesLasso(e, lasso.map { Vec(it.x + 500, it.y) }, 2.0))
    }
}
