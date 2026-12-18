package dev.martinvergara.pizarra.editor

import dev.martinvergara.pizarra.scene.Bounds
import dev.martinvergara.pizarra.scene.Vec
import dev.martinvergara.pizarra.scene.dist
import dev.martinvergara.pizarra.scene.distanceToSegment
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Turns a hand-drawn stroke into a clean shape when it is close enough to one: a straight line,
 * an arrow (a line ending in a "V"), a rectangle, an ellipse or a diamond. Points are in scene
 * coordinates.
 */
object ShapeRecognizer {
    sealed interface Result
    data class Line(val start: Vec, val end: Vec, val arrow: Boolean) : Result
    data class Closed(val kind: ShapeKind, val bounds: Bounds) : Result
    /** A closed shape with straight sides (a triangle, a pentagon…), drawn as a closed line. */
    data class Polygon(val corners: List<Vec>) : Result

    fun recognize(points: List<Vec>): Result? {
        val pts = dedupe(points)
        if (pts.size < 3) return null
        val length = pts.zipWithNext().sumOf { (a, b) -> dist(a, b) }
        val b = Bounds(pts.minOf { it.x }, pts.minOf { it.y }, pts.maxOf { it.x }, pts.maxOf { it.y })
        val diag = hypot(b.width, b.height)
        if (diag < 16) return null

        straight(pts, length)?.let { return it }
        arrow(pts, length)?.let { return it }

        val gap = dist(pts.first(), pts.last())
        if (gap > max(0.25 * diag, 0.12 * length)) return null
        if (b.width < 10 || b.height < 10) return null
        val cx = b.center.x; val cy = b.center.y
        val a = b.width / 2; val r = b.height / 2
        val tol = 0.11 * min(b.width, b.height) + 2
        // How far, on average, the stroke strays from each ideal outline
        val ellipse = pts.map { p ->
            val dx = (p.x - cx) / a; val dy = (p.y - cy) / r
            abs(sqrt(dx * dx + dy * dy) - 1) * min(a, r)
        }.average()
        val rect = pts.map { p -> min(min(abs(p.x - b.minX), abs(p.x - b.maxX)), min(abs(p.y - b.minY), abs(p.y - b.maxY))) }.average()
        val diamondCorners = listOf(Vec(cx, b.minY), Vec(b.maxX, cy), Vec(cx, b.maxY), Vec(b.minX, cy))
        val diamond = pts.map { p -> (0 until 4).minOf { i -> distanceToSegment(p, diamondCorners[i], diamondCorners[(i + 1) % 4]) } }.average()
        val best = listOf(ShapeKind.Rectangle to rect, ShapeKind.Ellipse to ellipse, ShapeKind.Diamond to diamond).minBy { it.second }
        if (best.second > tol) return polygon(pts, length, diag)
        // The stroke must go around the shape about once, not scribble over it
        val perimeter = when (best.first) {
            ShapeKind.Rectangle -> 2 * (b.width + b.height)
            ShapeKind.Diamond -> 2 * hypot(b.width, b.height)
            ShapeKind.Ellipse -> PI * (3 * (a + r) - sqrt((3 * a + r) * (a + 3 * r)))
        }
        if (length < 0.8 * perimeter || length > 1.45 * perimeter) return null
        // A rectangle must actually reach its corners, or a rounded blob passes as one
        if (best.first == ShapeKind.Rectangle) {
            val corners = listOf(Vec(b.minX, b.minY), Vec(b.maxX, b.minY), Vec(b.maxX, b.maxY), Vec(b.minX, b.maxY))
            if (corners.any { c -> pts.minOf { dist(it, c) } > 0.22 * min(b.width, b.height) + 4 }) return null
        }
        return Closed(best.first, b)
    }

    /** Straight sides between a few clear corners, and a stroke that goes around once. */
    private fun polygon(pts: List<Vec>, length: Double, diag: Double): Polygon? {
        val closed = pts + pts.first()
        val corners = dev.martinvergara.pizarra.scene.simplify(closed, 0.06 * diag).dropLast(1)
        if (corners.size !in 3..6) return null
        val ring = corners + corners.first()
        val perimeter = ring.zipWithNext().sumOf { (a, b) -> dist(a, b) }
        if (length < 0.85 * perimeter || length > 1.3 * perimeter) return null
        // Every point of the stroke lies near a side
        val dev = pts.map { p -> (0 until ring.size - 1).minOf { i -> distanceToSegment(p, ring[i], ring[i + 1]) } }
        if (dev.average() > 0.035 * diag + 1.5 || dev.max() > 0.1 * diag + 3) return null
        // Sides of very different directions only: no near-straight "corners"
        for (i in corners.indices) {
            val a = corners[(i + corners.size - 1) % corners.size]; val b = corners[i]; val c = corners[(i + 1) % corners.size]
            val v1 = Vec(a.x - b.x, a.y - b.y); val v2 = Vec(c.x - b.x, c.y - b.y)
            val cos = (v1.x * v2.x + v1.y * v2.y) / (hypot(v1.x, v1.y) * hypot(v2.x, v2.y) + 1e-9)
            if (cos < -0.94) return null
        }
        return Polygon(corners)
    }

    private fun straight(pts: List<Vec>, length: Double): Line? {
        val a = pts.first(); val z = pts.last()
        val chord = dist(a, z)
        if (chord < 16 || chord < 0.92 * length) return null
        val dev = pts.maxOf { distanceToSegment(it, a, z) }
        return if (dev < max(4.0, 0.06 * chord)) Line(a, z, arrow = false) else null
    }

    /** A straight shaft followed by a short head stroke going back on both sides of the tip. */
    private fun arrow(pts: List<Vec>, length: Double): Line? {
        // The tip is the point farthest from the start
        val start = pts.first()
        val tipIndex = pts.indices.maxBy { dist(start, pts[it]) }
        val tip = pts[tipIndex]
        val shaft = pts.subList(0, tipIndex + 1)
        val shaftLength = dist(start, tip)
        if (shaftLength < 40 || tipIndex < 2) return null
        if (shaft.maxOf { distanceToSegment(it, start, tip) } > max(5.0, 0.07 * shaftLength)) return null
        val head = pts.subList(tipIndex, pts.size)
        val headLength = length - shaft.zipWithNext().sumOf { (a, b) -> dist(a, b) }
        if (headLength < 0.12 * shaftLength || headLength > 1.2 * shaftLength) return null
        // The head must go back beside the shaft on both sides
        val dir = Vec((tip.x - start.x) / shaftLength, (tip.y - start.y) / shaftLength)
        var left = false; var right = false
        for (p in head) {
            val rel = Vec(p.x - tip.x, p.y - tip.y)
            val back = -(rel.x * dir.x + rel.y * dir.y)
            val side = rel.x * dir.y - rel.y * dir.x
            if (back > 0.05 * shaftLength) {
                if (side > 0.03 * shaftLength) left = true
                if (side < -0.03 * shaftLength) right = true
            }
        }
        return if (left && right) Line(start, tip, arrow = true) else null
    }

    private fun dedupe(points: List<Vec>): List<Vec> {
        val out = ArrayList<Vec>()
        for (p in points) if (out.isEmpty() || dist(out.last(), p) > 0.5) out.add(p)
        return out
    }
}
