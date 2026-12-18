package dev.martinvergara.pizarra.scene

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

fun rotate(p: Vec, center: Vec, angle: Double): Vec {
    if (angle == 0.0) return p
    val c = cos(angle)
    val s = sin(angle)
    val dx = p.x - center.x
    val dy = p.y - center.y
    return Vec(dx * c - dy * s + center.x, dx * s + dy * c + center.y)
}

/** Bounds of the element after rotation. */
fun rotatedBounds(e: Element): Bounds {
    val b = e.localBounds()
    if (e.angle == 0.0) return b
    val c = b.center
    val corners = listOf(Vec(b.minX, b.minY), Vec(b.maxX, b.minY), Vec(b.maxX, b.maxY), Vec(b.minX, b.maxY)).map { rotate(it, c, e.angle) }
    return Bounds(corners.minOf { it.x }, corners.minOf { it.y }, corners.maxOf { it.x }, corners.maxOf { it.y })
}

fun distanceToSegment(p: Vec, a: Vec, b: Vec): Double {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val l2 = dx * dx + dy * dy
    if (l2 == 0.0) return hypot(p.x - a.x, p.y - a.y)
    val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / l2).coerceIn(0.0, 1.0)
    return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
}

fun segmentsIntersect(a: Vec, b: Vec, c: Vec, d: Vec): Boolean {
    fun cross(o: Vec, p: Vec, q: Vec) = (p.x - o.x) * (q.y - o.y) - (p.y - o.y) * (q.x - o.x)
    val d1 = cross(c, d, a)
    val d2 = cross(c, d, b)
    val d3 = cross(a, b, c)
    val d4 = cross(a, b, d)
    return ((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))
}

fun pointInPolygon(p: Vec, polygon: List<Vec>): Boolean {
    var inside = false
    var j = polygon.lastIndex
    for (i in polygon.indices) {
        val a = polygon[i]
        val b = polygon[j]
        if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) inside = !inside
        j = i
    }
    return inside
}

/** Outline of the element in its own (unrotated) frame, in scene coordinates. Closed shapes repeat no point. */
fun outline(e: Element): List<Vec> = when (e.type) {
    ElementType.RECTANGLE, ElementType.TEXT, ElementType.IMAGE -> listOf(
        Vec(e.x, e.y), Vec(e.x + e.width, e.y), Vec(e.x + e.width, e.y + e.height), Vec(e.x, e.y + e.height),
    )
    ElementType.DIAMOND -> listOf(
        Vec(e.x + e.width / 2, e.y), Vec(e.x + e.width, e.y + e.height / 2),
        Vec(e.x + e.width / 2, e.y + e.height), Vec(e.x, e.y + e.height / 2),
    )
    ElementType.ELLIPSE -> (0 until 48).map { i ->
        val t = i / 48.0 * Math.PI * 2
        Vec(e.x + e.width / 2 + e.width / 2 * cos(t), e.y + e.height / 2 + e.height / 2 * sin(t))
    }
    else -> if (e.hasPoints) e.points.map { Vec(e.x + it.x, e.y + it.y) } else listOf(
        Vec(e.x, e.y), Vec(e.x + e.width, e.y), Vec(e.x + e.width, e.y + e.height), Vec(e.x, e.y + e.height),
    )
}

val Element.isClosedShape get() = type in ElementType.shapes || type == ElementType.TEXT || type == ElementType.IMAGE || type !in ElementType.editable

/** Outline rotated into scene space. */
fun worldOutline(e: Element): List<Vec> {
    val c = e.center()
    return outline(e).map { rotate(it, c, e.angle) }
}

/**
 * Is [p] (scene coordinates) on the element? Strokes count within [tolerance]; filled or text
 * elements also count inside.
 */
fun hitTest(e: Element, p: Vec, tolerance: Double): Boolean {
    if (e.isDeleted) return false
    if (!rotatedBounds(e).contains(p, tolerance + e.strokeWidth * 2)) return false
    val local = rotate(p, e.center(), -e.angle)
    val pts = outline(e)
    val closed = e.isClosedShape
    val filledInside = e.type == ElementType.TEXT || e.type == ElementType.IMAGE || e.type !in ElementType.editable ||
        (closed && e.backgroundColor != "transparent")
    if (filledInside && pointInPolygon(local, pts)) return true
    val tol = tolerance + e.strokeWidth * if (e.isFreedraw) 2.0 else 0.5
    val last = if (closed) pts.size else pts.size - 1
    for (i in 0 until last) {
        if (distanceToSegment(local, pts[i], pts[(i + 1) % pts.size]) <= tol) return true
    }
    if (pts.size == 1) return hypot(local.x - pts[0].x, local.y - pts[0].y) <= tol
    return false
}

/** Does the element cross the polyline (eraser path)? */
fun intersectsPath(e: Element, path: List<Vec>, radius: Double): Boolean {
    if (path.isEmpty()) return false
    val pathBounds = Bounds(path.minOf { it.x }, path.minOf { it.y }, path.maxOf { it.x }, path.maxOf { it.y }).inflate(radius)
    if (!rotatedBounds(e).inflate(e.strokeWidth).intersects(pathBounds)) return false
    return path.any { hitTest(e, it, radius) } || run {
        val outline = worldOutline(e)
        val segs = if (e.isClosedShape) outline.size else outline.size - 1
        (1 until path.size).any { i -> (0 until segs).any { j -> segmentsIntersect(path[i - 1], path[i], outline[j], outline[(j + 1) % outline.size]) } }
    }
}

/** Lasso selection: most of the element lies inside the polygon. */
fun insideLasso(e: Element, lasso: List<Vec>): Boolean {
    if (lasso.size < 3) return false
    val pts = worldOutline(e)
    if (pts.isEmpty()) return false
    val step = max(1, pts.size / 64)
    var inside = 0
    var total = 0
    for (i in pts.indices step step) {
        total++
        if (pointInPolygon(pts[i], lasso)) inside++
    }
    return inside >= total * 0.8
}

/** Lasso selection by contact: any part of the element is inside, or the lasso crosses it. */
fun touchesLasso(e: Element, lasso: List<Vec>, tolerance: Double): Boolean {
    if (lasso.size < 3) return false
    val pts = worldOutline(e)
    if (pts.isEmpty()) return false
    if (pts.any { pointInPolygon(it, lasso) }) return true
    return intersectsPath(e, lasso + lasso.first(), tolerance)
}

fun pathLength(points: List<Vec>): Double {
    var len = 0.0
    for (i in 1 until points.size) len += hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
    return len
}

/** Ramer–Douglas–Peucker simplification. */
fun simplify(points: List<Vec>, epsilon: Double): List<Vec> {
    if (points.size < 3) return points
    var maxDist = 0.0
    var index = 0
    for (i in 1 until points.lastIndex) {
        val d = distanceToSegment(points[i], points.first(), points.last())
        if (d > maxDist) { maxDist = d; index = i }
    }
    return if (maxDist > epsilon) {
        simplify(points.subList(0, index + 1), epsilon).dropLast(1) + simplify(points.subList(index, points.size), epsilon)
    } else listOf(points.first(), points.last())
}

/** Where the ray from [from] toward the element's center first meets its outline. */
fun outlineIntersection(e: Element, from: Vec): Vec? {
    val c = e.center()
    val outline = worldOutline(e)
    var best: Vec? = null
    var bestDist = Double.MAX_VALUE
    for (i in outline.indices) {
        val a = outline[i]
        val b = outline[(i + 1) % outline.size]
        val hit = lineIntersection(from, c, a, b) ?: continue
        val d = hypot(hit.x - from.x, hit.y - from.y)
        if (d < bestDist) { bestDist = d; best = hit }
    }
    return best
}

private fun lineIntersection(p1: Vec, p2: Vec, p3: Vec, p4: Vec): Vec? {
    val d = (p1.x - p2.x) * (p3.y - p4.y) - (p1.y - p2.y) * (p3.x - p4.x)
    if (abs(d) < 1e-9) return null
    val t = ((p1.x - p3.x) * (p3.y - p4.y) - (p1.y - p3.y) * (p3.x - p4.x)) / d
    val u = -((p1.x - p2.x) * (p1.y - p3.y) - (p1.y - p2.y) * (p1.x - p3.x)) / d
    if (t < 0 || t > 1 || u < 0 || u > 1) return null
    return Vec(p1.x + t * (p2.x - p1.x), p1.y + t * (p2.y - p1.y))
}

fun dist(a: Vec, b: Vec) = hypot(a.x - b.x, a.y - b.y)

fun clampMin(v: Double, m: Double) = if (abs(v) < m) (if (v < 0) -m else m) else v

@Suppress("unused")
fun mid(a: Double, b: Double) = (a + b) / 2

@Suppress("unused")
fun sq(v: Double) = v * v

@Suppress("unused")
fun root(v: Double) = sqrt(v)

@Suppress("unused")
fun minOf3(a: Double, b: Double, c: Double) = min(a, min(b, c))
