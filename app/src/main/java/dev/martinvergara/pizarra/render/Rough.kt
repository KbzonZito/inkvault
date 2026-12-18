/*
 * Port of rough.js (https://github.com/rough-stuff/rough)
 * Copyright (c) 2019 Preet Shihn. MIT License; see the licenses screen in the app.
 */
package dev.martinvergara.pizarra.render

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Port of rough.js 4.6 (MIT, Preet Shihn) and the helpers it uses (hachure-fill, points-on-curve,
 * points-on-path). Excalidraw draws every shape with it, seeded per element, so porting it
 * faithfully makes a drawing look the same here and in Obsidian.
 */

class RoughRandom(private var seed: Int) {
    fun next(): Double {
        if (seed != 0) {
            seed = 48271 * seed // Math.imul: 32-bit wrap-around, as Kotlin Int does
            return ((Int.MAX_VALUE and seed).toDouble()) / 2.0.pow(31)
        }
        return Math.random()
    }
}

data class RoughOptions(
    var maxRandomnessOffset: Double = 2.0,
    var roughness: Double = 1.0,
    var bowing: Double = 1.0,
    var stroke: String = "#000",
    var strokeWidth: Double = 1.0,
    var curveTightness: Double = 0.0,
    var curveFitting: Double = 0.95,
    var curveStepCount: Double = 9.0,
    var fillStyle: String = "hachure",
    var fillWeight: Double = -1.0,
    var hachureAngle: Double = -41.0,
    var hachureGap: Double = -1.0,
    var seed: Int = 0,
    var disableMultiStroke: Boolean = false,
    var disableMultiStrokeFill: Boolean = false,
    var preserveVertices: Boolean = false,
    var fillShapeRoughnessGain: Double = 0.8,
    var fill: String? = null,
    var strokeLineDash: DoubleArray? = null,
    /** Shared by copies, like the JavaScript object spread shares it. */
    var randomizer: RoughRandom? = null,
)

enum class OpType { Move, BCurveTo, LineTo }

class Op(val op: OpType, val data: DoubleArray)

enum class OpSetType { Path, FillPath, FillSketch }

class OpSet(var type: OpSetType, val ops: List<Op>)

class Drawable(val shape: String, val sets: List<OpSet>, val options: RoughOptions)

typealias P = DoubleArray

private fun p(x: Double, y: Double) = doubleArrayOf(x, y)

object Rough {
    // ---- generator ----

    fun line(x1: Double, y1: Double, x2: Double, y2: Double, opts: RoughOptions): Drawable {
        val o = opts.fresh()
        return Drawable("line", listOf(OpSet(OpSetType.Path, doubleLine(x1, y1, x2, y2, o))), o)
    }

    fun rectangle(x: Double, y: Double, w: Double, h: Double, opts: RoughOptions): Drawable {
        val o = opts.fresh()
        val paths = ArrayList<OpSet>()
        val outline = polygonOps(listOf(p(x, y), p(x + w, y), p(x + w, y + h), p(x, y + h)), o)
        if (o.fill != null) {
            val points = listOf(p(x, y), p(x + w, y), p(x + w, y + h), p(x, y + h))
            paths.add(if (o.fillStyle == "solid") solidFillPolygon(listOf(points), o) else patternFillPolygons(listOf(points), o))
        }
        if (o.stroke != "none") paths.add(outline)
        return Drawable("rectangle", paths, o)
    }

    fun ellipse(x: Double, y: Double, w: Double, h: Double, opts: RoughOptions): Drawable {
        val o = opts.fresh()
        val paths = ArrayList<OpSet>()
        val params = generateEllipseParams(w, h, o)
        val response = ellipseWithParams(x, y, o, params)
        if (o.fill != null) {
            if (o.fillStyle == "solid") {
                val shape = ellipseWithParams(x, y, o, params).second
                shape.type = OpSetType.FillPath
                paths.add(shape)
            } else {
                paths.add(patternFillPolygons(listOf(response.first), o))
            }
        }
        if (o.stroke != "none") paths.add(response.second)
        return Drawable("ellipse", paths, o)
    }

    fun circle(x: Double, y: Double, d: Double, o: RoughOptions) = ellipse(x, y, d, d, o)

    fun linearPath(points: List<P>, opts: RoughOptions): Drawable {
        val o = opts.fresh()
        return Drawable("linearPath", listOf(linearPathOps(points, false, o)), o)
    }

    private fun RoughOptions.fresh() = copy(randomizer = null)

    fun polygon(points: List<P>, opts: RoughOptions): Drawable {
        val o = opts.fresh()
        val paths = ArrayList<OpSet>()
        val outline = linearPathOps(points, true, o)
        if (o.fill != null) {
            paths.add(if (o.fillStyle == "solid") solidFillPolygon(listOf(points), o) else patternFillPolygons(listOf(points), o))
        }
        if (o.stroke != "none") paths.add(outline)
        return Drawable("polygon", paths, o)
    }

    fun curve(points: List<P>, opts: RoughOptions): Drawable {
        val o = opts.fresh()
        val paths = ArrayList<OpSet>()
        val outline = curveOps(points, o)
        if (o.fill != null && o.fill != "none") {
            if (o.fillStyle == "solid") {
                val fillShape = curveOps(points, o.copy(disableMultiStroke = true, roughness = if (o.roughness != 0.0) o.roughness + o.fillShapeRoughnessGain else 0.0))
                paths.add(OpSet(OpSetType.FillPath, mergedShape(fillShape.ops)))
            } else {
                val polyPoints = ArrayList<P>()
                if (points.size < 3) polyPoints.addAll(points)
                else if (points.size == 3) polyPoints.addAll(pointsOnBezierCurves(curveToBezier(listOf(points[0], points[0], points[1], points[2])), 10.0, (1 + o.roughness) / 2))
                else polyPoints.addAll(pointsOnBezierCurves(curveToBezier(points), 10.0, (1 + o.roughness) / 2))
                if (polyPoints.isNotEmpty()) paths.add(patternFillPolygons(listOf(polyPoints), o))
            }
        }
        if (o.stroke != "none") paths.add(outline)
        return Drawable("curve", paths, o)
    }

    /** rough.js `path` for already-normalized segments (Excalidraw only emits M, L, Q, C, Z). */
    fun path(segments: List<PathSegment>, opts: RoughOptions): Drawable {
        val o = opts.fresh()
        val paths = ArrayList<OpSet>()
        if (segments.isEmpty()) return Drawable("path", paths, o)
        val normalized = normalize(segments)
        val hasFill = o.fill != null && o.fill != "transparent" && o.fill != "none"
        val distance = (1 + o.roughness) / 2
        val sets = pointsOnPath(normalized, 1.0, distance)
        val shape = svgPath(normalized, o)
        if (hasFill) {
            if (o.fillStyle == "solid") {
                if (sets.size == 1) {
                    val fillShape = svgPath(normalized, o.copy(disableMultiStroke = true, roughness = if (o.roughness != 0.0) o.roughness + o.fillShapeRoughnessGain else 0.0))
                    paths.add(OpSet(OpSetType.FillPath, mergedShape(fillShape.ops)))
                } else {
                    paths.add(solidFillPolygon(sets, o))
                }
            } else {
                paths.add(patternFillPolygons(sets, o))
            }
        }
        if (o.stroke != "none") paths.add(shape)
        return Drawable("path", paths, o)
    }

    private fun mergedShape(input: List<Op>) = input.filterIndexed { i, d -> i == 0 || d.op != OpType.Move }

    // ---- renderer ----

    private fun linearPathOps(points: List<P>, close: Boolean, o: RoughOptions): OpSet {
        val len = points.size
        if (len > 2) {
            val ops = ArrayList<Op>()
            for (i in 0 until len - 1) ops.addAll(doubleLine(points[i][0], points[i][1], points[i + 1][0], points[i + 1][1], o))
            if (close) ops.addAll(doubleLine(points[len - 1][0], points[len - 1][1], points[0][0], points[0][1], o))
            return OpSet(OpSetType.Path, ops)
        } else if (len == 2) {
            return OpSet(OpSetType.Path, doubleLine(points[0][0], points[0][1], points[1][0], points[1][1], o))
        }
        return OpSet(OpSetType.Path, emptyList())
    }

    private fun polygonOps(points: List<P>, o: RoughOptions) = linearPathOps(points, true, o)

    private fun curveOps(points: List<P>, o: RoughOptions): OpSet {
        if (points.isEmpty()) return OpSet(OpSetType.Path, emptyList())
        val o1 = curveWithOffset(points, 1 * (1 + o.roughness * 0.2), o)
        val o2 = if (o.disableMultiStroke) emptyList() else curveWithOffset(points, 1.5 * (1 + o.roughness * 0.22), cloneOptionsAlterSeed(o))
        return OpSet(OpSetType.Path, o1 + o2)
    }

    private fun generateEllipseParams(width: Double, height: Double, o: RoughOptions): Triple<Double, Double, Double> {
        val psq = sqrt(PI * 2 * sqrt(((width / 2).pow(2) + (height / 2).pow(2)) / 2))
        val stepCount = ceil(max(o.curveStepCount, (o.curveStepCount / sqrt(200.0)) * psq))
        val increment = (PI * 2) / stepCount
        var rx = abs(width / 2)
        var ry = abs(height / 2)
        val curveFitRandomness = 1 - o.curveFitting
        rx += offsetOpt(rx * curveFitRandomness, o)
        ry += offsetOpt(ry * curveFitRandomness, o)
        return Triple(increment, rx, ry)
    }

    private fun ellipseWithParams(x: Double, y: Double, o: RoughOptions, params: Triple<Double, Double, Double>): Pair<List<P>, OpSet> {
        val (increment, rx, ry) = params
        val (ap1, cp1) = computeEllipsePoints(increment, x, y, rx, ry, 1.0, increment * offset(0.1, offset(0.4, 1.0, o), o), o)
        var o1 = curve(ap1, null, o)
        if (!o.disableMultiStroke && o.roughness != 0.0) {
            val (ap2) = computeEllipsePoints(increment, x, y, rx, ry, 1.5, 0.0, o)
            o1 = o1 + curve(ap2, null, o)
        }
        return cp1 to OpSet(OpSetType.Path, o1)
    }

    private fun svgPath(segments: List<PathSegment>, o: RoughOptions): OpSet {
        val ops = ArrayList<Op>()
        var first = p(0.0, 0.0)
        var current = p(0.0, 0.0)
        for (s in segments) {
            val d = s.data
            when (s.key) {
                'M' -> { current = p(d[0], d[1]); first = p(d[0], d[1]) }
                'L' -> { ops.addAll(doubleLine(current[0], current[1], d[0], d[1], o)); current = p(d[0], d[1]) }
                'C' -> { ops.addAll(bezierTo(d[0], d[1], d[2], d[3], d[4], d[5], current, o)); current = p(d[4], d[5]) }
                'Z' -> { ops.addAll(doubleLine(current[0], current[1], first[0], first[1], o)); current = p(first[0], first[1]) }
            }
        }
        return OpSet(OpSetType.Path, ops)
    }

    private fun solidFillPolygon(polygonList: List<List<P>>, o: RoughOptions): OpSet {
        val ops = ArrayList<Op>()
        for (points in polygonList) {
            if (points.size > 2) {
                val offset = o.maxRandomnessOffset
                ops.add(Op(OpType.Move, p(points[0][0] + offsetOpt(offset, o), points[0][1] + offsetOpt(offset, o))))
                for (i in 1 until points.size) {
                    ops.add(Op(OpType.LineTo, p(points[i][0] + offsetOpt(offset, o), points[i][1] + offsetOpt(offset, o))))
                }
            }
        }
        return OpSet(OpSetType.FillPath, ops)
    }

    private fun patternFillPolygons(polygonList: List<List<P>>, o: RoughOptions): OpSet = when (o.fillStyle) {
        "zigzag" -> zigzagFill(polygonList, o)
        "cross-hatch" -> {
            val set = hachureFill(polygonList, o)
            val set2 = hachureFill(polygonList, o.copy(hachureAngle = o.hachureAngle + 90))
            OpSet(OpSetType.FillSketch, set.ops + set2.ops)
        }
        else -> hachureFill(polygonList, o)
    }

    private fun hachureFill(polygonList: List<List<P>>, o: RoughOptions): OpSet {
        val lines = polygonHachureLines(polygonList, o)
        return OpSet(OpSetType.FillSketch, renderLines(lines, o))
    }

    private fun renderLines(lines: List<Pair<P, P>>, o: RoughOptions): List<Op> {
        val ops = ArrayList<Op>()
        for ((a, b) in lines) ops.addAll(doubleLine(a[0], a[1], b[0], b[1], o, filling = true))
        return ops
    }

    private fun zigzagFill(polygonList: List<List<P>>, o: RoughOptions): OpSet {
        var gap = o.hachureGap
        if (gap < 0) gap = o.strokeWidth * 4
        gap = max(gap, 0.1)
        val lines = polygonHachureLines(polygonList, o.copy(hachureGap = gap))
        val zigZagAngle = (PI / 180) * o.hachureAngle
        val zigzagLines = ArrayList<Pair<P, P>>()
        val dgx = gap * 0.5 * cos(zigZagAngle)
        val dgy = gap * 0.5 * sin(zigZagAngle)
        for ((p1, p2) in lines) {
            if (kotlin.math.hypot(p1[0] - p2[0], p1[1] - p2[1]) != 0.0) {
                zigzagLines.add(p(p1[0] - dgx, p1[1] + dgy) to p2.copyOf())
                zigzagLines.add(p(p1[0] + dgx, p1[1] - dgy) to p2.copyOf())
            }
        }
        return OpSet(OpSetType.FillSketch, renderLines(zigzagLines, o))
    }

    private fun polygonHachureLines(polygonList: List<List<P>>, o: RoughOptions): List<Pair<P, P>> {
        val angle = o.hachureAngle + 90
        var gap = o.hachureGap
        if (gap < 0) gap = o.strokeWidth * 4
        gap = jsRound(max(gap, 0.1))
        var skipOffset = 1.0
        if (o.roughness >= 1) {
            val r = o.randomizer?.next() ?: 0.0
            if ((if (r != 0.0) r else Math.random()) > 0.7) skipOffset = gap
        }
        return hachureLines(polygonList, gap, angle, if (skipOffset != 0.0) skipOffset else 1.0)
    }

    private fun cloneOptionsAlterSeed(o: RoughOptions): RoughOptions =
        o.copy(randomizer = null, seed = if (o.seed != 0) o.seed + 1 else o.seed)

    private fun random(o: RoughOptions): Double {
        val r = o.randomizer ?: RoughRandom(o.seed).also { o.randomizer = it }
        return r.next()
    }

    private fun offset(min: Double, max: Double, o: RoughOptions, roughnessGain: Double = 1.0) =
        o.roughness * roughnessGain * ((random(o) * (max - min)) + min)

    private fun offsetOpt(x: Double, o: RoughOptions, roughnessGain: Double = 1.0) = offset(-x, x, o, roughnessGain)

    private fun doubleLine(x1: Double, y1: Double, x2: Double, y2: Double, o: RoughOptions, filling: Boolean = false): List<Op> {
        val singleStroke = if (filling) o.disableMultiStrokeFill else o.disableMultiStroke
        val o1 = line(x1, y1, x2, y2, o, true, false)
        if (singleStroke) return o1
        return o1 + line(x1, y1, x2, y2, o, true, true)
    }

    private fun line(x1: Double, y1: Double, x2: Double, y2: Double, o: RoughOptions, move: Boolean, overlay: Boolean): List<Op> {
        val lengthSq = (x1 - x2).pow(2) + (y1 - y2).pow(2)
        val length = sqrt(lengthSq)
        val roughnessGain = when {
            length < 200 -> 1.0
            length > 500 -> 0.4
            else -> -0.0016668 * length + 1.233334
        }
        var offset = o.maxRandomnessOffset
        if (offset * offset * 100 > lengthSq) offset = length / 10
        val halfOffset = offset / 2
        val divergePoint = 0.2 + random(o) * 0.2
        var midDispX = o.bowing * o.maxRandomnessOffset * (y2 - y1) / 200
        var midDispY = o.bowing * o.maxRandomnessOffset * (x1 - x2) / 200
        midDispX = offsetOpt(midDispX, o, roughnessGain)
        midDispY = offsetOpt(midDispY, o, roughnessGain)
        val ops = ArrayList<Op>(2)
        val randomHalf = { offsetOpt(halfOffset, o, roughnessGain) }
        val randomFull = { offsetOpt(offset, o, roughnessGain) }
        val preserve = o.preserveVertices
        if (move) {
            if (overlay) {
                val mx = x1 + if (preserve) 0.0 else randomHalf()
                val my = y1 + if (preserve) 0.0 else randomHalf()
                ops.add(Op(OpType.Move, p(mx, my)))
            } else {
                val mx = x1 + if (preserve) 0.0 else offsetOpt(offset, o, roughnessGain)
                val my = y1 + if (preserve) 0.0 else offsetOpt(offset, o, roughnessGain)
                ops.add(Op(OpType.Move, p(mx, my)))
            }
        }
        val r = if (overlay) randomHalf else randomFull
        val c1x = midDispX + x1 + (x2 - x1) * divergePoint + r()
        val c1y = midDispY + y1 + (y2 - y1) * divergePoint + r()
        val c2x = midDispX + x1 + 2 * (x2 - x1) * divergePoint + r()
        val c2y = midDispY + y1 + 2 * (y2 - y1) * divergePoint + r()
        val ex = x2 + if (preserve) 0.0 else r()
        val ey = y2 + if (preserve) 0.0 else r()
        ops.add(Op(OpType.BCurveTo, doubleArrayOf(c1x, c1y, c2x, c2y, ex, ey)))
        return ops
    }

    private fun curveWithOffset(points: List<P>, offset: Double, o: RoughOptions): List<Op> {
        if (points.isEmpty()) return emptyList()
        val ps = ArrayList<P>()
        ps.add(p(points[0][0] + offsetOpt(offset, o), points[0][1] + offsetOpt(offset, o)))
        ps.add(p(points[0][0] + offsetOpt(offset, o), points[0][1] + offsetOpt(offset, o)))
        for (i in 1 until points.size) {
            ps.add(p(points[i][0] + offsetOpt(offset, o), points[i][1] + offsetOpt(offset, o)))
            if (i == points.size - 1) ps.add(p(points[i][0] + offsetOpt(offset, o), points[i][1] + offsetOpt(offset, o)))
        }
        return curve(ps, null, o)
    }

    private fun curve(points: List<P>, closePoint: P?, o: RoughOptions): List<Op> {
        val len = points.size
        val ops = ArrayList<Op>()
        if (len > 3) {
            val s = 1 - o.curveTightness
            ops.add(Op(OpType.Move, p(points[1][0], points[1][1])))
            var i = 1
            while (i + 2 < len) {
                val v = points[i]
                val b1x = v[0] + (s * points[i + 1][0] - s * points[i - 1][0]) / 6
                val b1y = v[1] + (s * points[i + 1][1] - s * points[i - 1][1]) / 6
                val b2x = points[i + 1][0] + (s * points[i][0] - s * points[i + 2][0]) / 6
                val b2y = points[i + 1][1] + (s * points[i][1] - s * points[i + 2][1]) / 6
                ops.add(Op(OpType.BCurveTo, doubleArrayOf(b1x, b1y, b2x, b2y, points[i + 1][0], points[i + 1][1])))
                i++
            }
            if (closePoint != null && closePoint.size == 2) {
                val ro = o.maxRandomnessOffset
                ops.add(Op(OpType.LineTo, p(closePoint[0] + offsetOpt(ro, o), closePoint[1] + offsetOpt(ro, o))))
            }
        } else if (len == 3) {
            ops.add(Op(OpType.Move, p(points[1][0], points[1][1])))
            ops.add(Op(OpType.BCurveTo, doubleArrayOf(points[1][0], points[1][1], points[2][0], points[2][1], points[2][0], points[2][1])))
        } else if (len == 2) {
            ops.addAll(line(points[0][0], points[0][1], points[1][0], points[1][1], o, true, true))
        }
        return ops
    }

    private fun computeEllipsePoints(
        incrementIn: Double, cx: Double, cy: Double, rx: Double, ry: Double, offset: Double, overlap: Double, o: RoughOptions,
    ): Pair<List<P>, List<P>> {
        var increment = incrementIn
        val coreOnly = o.roughness == 0.0
        val corePoints = ArrayList<P>()
        val allPoints = ArrayList<P>()
        if (coreOnly) {
            increment /= 4
            allPoints.add(p(cx + rx * cos(-increment), cy + ry * sin(-increment)))
            var angle = 0.0
            while (angle <= PI * 2) {
                val pt = p(cx + rx * cos(angle), cy + ry * sin(angle))
                corePoints.add(pt); allPoints.add(pt)
                angle += increment
            }
            allPoints.add(p(cx + rx * cos(0.0), cy + ry * sin(0.0)))
            allPoints.add(p(cx + rx * cos(increment), cy + ry * sin(increment)))
        } else {
            val radOffset = offsetOpt(0.5, o) - (PI / 2)
            allPoints.add(p(offsetOpt(offset, o) + cx + 0.9 * rx * cos(radOffset - increment), offsetOpt(offset, o) + cy + 0.9 * ry * sin(radOffset - increment)))
            val endAngle = PI * 2 + radOffset - 0.01
            var angle = radOffset
            while (angle < endAngle) {
                val pt = p(offsetOpt(offset, o) + cx + rx * cos(angle), offsetOpt(offset, o) + cy + ry * sin(angle))
                corePoints.add(pt); allPoints.add(pt)
                angle += increment
            }
            allPoints.add(p(offsetOpt(offset, o) + cx + rx * cos(radOffset + PI * 2 + overlap * 0.5), offsetOpt(offset, o) + cy + ry * sin(radOffset + PI * 2 + overlap * 0.5)))
            allPoints.add(p(offsetOpt(offset, o) + cx + 0.98 * rx * cos(radOffset + overlap), offsetOpt(offset, o) + cy + 0.98 * ry * sin(radOffset + overlap)))
            allPoints.add(p(offsetOpt(offset, o) + cx + 0.9 * rx * cos(radOffset + overlap * 0.5), offsetOpt(offset, o) + cy + 0.9 * ry * sin(radOffset + overlap * 0.5)))
        }
        return allPoints to corePoints
    }

    private fun bezierTo(x1: Double, y1: Double, x2: Double, y2: Double, x: Double, y: Double, current: P, o: RoughOptions): List<Op> {
        val ops = ArrayList<Op>()
        val base = if (o.maxRandomnessOffset != 0.0) o.maxRandomnessOffset else 1.0
        val ros = doubleArrayOf(base, base + 0.3)
        val iterations = if (o.disableMultiStroke) 1 else 2
        val preserve = o.preserveVertices
        for (i in 0 until iterations) {
            if (i == 0) {
                ops.add(Op(OpType.Move, p(current[0], current[1])))
            } else {
                val mx = current[0] + if (preserve) 0.0 else offsetOpt(ros[0], o)
                val my = current[1] + if (preserve) 0.0 else offsetOpt(ros[0], o)
                ops.add(Op(OpType.Move, p(mx, my)))
            }
            val f = if (preserve) p(x, y) else p(x + offsetOpt(ros[i], o), y + offsetOpt(ros[i], o))
            val a = x1 + offsetOpt(ros[i], o)
            val b = y1 + offsetOpt(ros[i], o)
            val c = x2 + offsetOpt(ros[i], o)
            val d = y2 + offsetOpt(ros[i], o)
            ops.add(Op(OpType.BCurveTo, doubleArrayOf(a, b, c, d, f[0], f[1])))
        }
        return ops
    }

    // ---- hachure-fill ----

    private fun hachureLines(polygons: List<List<P>>, hachureGap: Double, angle: Double, stepOffset: Double): List<Pair<P, P>> {
        val gap = max(hachureGap, 0.1)
        // Work on copies: the original rotates the caller's points in place and back
        val polygonList = polygons.map { poly -> poly.map { it.copyOf() } }
        val center = p(0.0, 0.0)
        if (angle != 0.0) polygonList.forEach { rotatePoints(it, center, angle) }
        val lines = straightHachureLines(polygonList, gap, stepOffset)
        if (angle != 0.0) {
            val pts = ArrayList<P>()
            lines.forEach { pts.add(it.first); pts.add(it.second) }
            rotatePoints(pts, center, -angle)
        }
        return lines
    }

    private fun rotatePoints(points: List<P>, center: P, degrees: Double) {
        val a = (PI / 180) * degrees
        val c = cos(a)
        val s = sin(a)
        for (pt in points) {
            val x = pt[0]
            val y = pt[1]
            pt[0] = ((x - center[0]) * c) - ((y - center[1]) * s) + center[0]
            pt[1] = ((x - center[0]) * s) + ((y - center[1]) * c) + center[1]
        }
    }

    private class Edge(val ymin: Double, val ymax: Double, var x: Double, val islope: Double)

    private fun straightHachureLines(polygons: List<List<P>>, gapIn: Double, stepOffset: Double): List<Pair<P, P>> {
        val vertexArray = ArrayList<List<P>>()
        for (polygon in polygons) {
            if (polygon.isEmpty()) continue
            val vertices = ArrayList(polygon)
            val first = vertices[0]
            val last = vertices[vertices.size - 1]
            if (!(first[0] == last[0] && first[1] == last[1])) vertices.add(p(first[0], first[1]))
            if (vertices.size > 2) vertexArray.add(vertices)
        }
        val lines = ArrayList<Pair<P, P>>()
        val gap = max(gapIn, 0.1)
        val edges = ArrayList<Edge>()
        for (vertices in vertexArray) {
            for (i in 0 until vertices.size - 1) {
                val p1 = vertices[i]
                val p2 = vertices[i + 1]
                if (p1[1] != p2[1]) {
                    val ymin = kotlin.math.min(p1[1], p2[1])
                    edges.add(Edge(ymin, max(p1[1], p2[1]), if (ymin == p1[1]) p1[0] else p2[0], (p2[0] - p1[0]) / (p2[1] - p1[1])))
                }
            }
        }
        edges.sortWith { e1, e2 ->
            when {
                e1.ymin < e2.ymin -> -1
                e1.ymin > e2.ymin -> 1
                e1.x < e2.x -> -1
                e1.x > e2.x -> 1
                e1.ymax == e2.ymax -> 0
                else -> if (e1.ymax - e2.ymax > 0) 1 else -1
            }
        }
        if (edges.isEmpty()) return lines
        var activeEdges = ArrayList<Edge>()
        var y = edges[0].ymin
        var iteration = 0
        while (activeEdges.isNotEmpty() || edges.isNotEmpty()) {
            if (edges.isNotEmpty()) {
                var ix = -1
                for (i in edges.indices) {
                    if (edges[i].ymin > y) break
                    ix = i
                }
                val removed = edges.subList(0, ix + 1).toList()
                repeat(ix + 1) { edges.removeAt(0) }
                activeEdges.addAll(removed)
            }
            activeEdges = ArrayList(activeEdges.filter { it.ymax > y })
            activeEdges.sortWith { a, b -> if (a.x == b.x) 0 else if (a.x - b.x > 0) 1 else -1 }
            if (stepOffset != 1.0 || jsMod(iteration.toDouble(), gap) == 0.0) {
                if (activeEdges.size > 1) {
                    var i = 0
                    while (i < activeEdges.size) {
                        val nexti = i + 1
                        if (nexti >= activeEdges.size) break
                        lines.add(p(jsRound(activeEdges[i].x), y) to p(jsRound(activeEdges[nexti].x), y))
                        i += 2
                    }
                }
            }
            y += stepOffset
            activeEdges.forEach { it.x = it.x + stepOffset * it.islope }
            iteration++
        }
        return lines
    }

    // ---- points-on-curve / points-on-path ----

    fun curveToBezier(pointsIn: List<P>, curveTightness: Double = 0.0): List<P> {
        val len = pointsIn.size
        require(len >= 3) { "A curve must have at least three points." }
        val out = ArrayList<P>()
        if (len == 3) {
            out.add(pointsIn[0].copyOf()); out.add(pointsIn[1].copyOf()); out.add(pointsIn[2].copyOf()); out.add(pointsIn[2].copyOf())
        } else {
            val points = ArrayList<P>()
            points.add(pointsIn[0]); points.add(pointsIn[0])
            for (i in 1 until pointsIn.size) {
                points.add(pointsIn[i])
                if (i == pointsIn.size - 1) points.add(pointsIn[i])
            }
            val s = 1 - curveTightness
            out.add(points[0].copyOf())
            var i = 1
            while (i + 2 < points.size) {
                val v = points[i]
                out.add(p(v[0] + (s * points[i + 1][0] - s * points[i - 1][0]) / 6, v[1] + (s * points[i + 1][1] - s * points[i - 1][1]) / 6))
                out.add(p(points[i + 1][0] + (s * points[i][0] - s * points[i + 2][0]) / 6, points[i + 1][1] + (s * points[i][1] - s * points[i + 2][1]) / 6))
                out.add(p(points[i + 1][0], points[i + 1][1]))
                i++
            }
        }
        return out
    }

    fun pointsOnBezierCurves(points: List<P>, tolerance: Double = 0.15, distance: Double = 0.0): List<P> {
        val newPoints = ArrayList<P>()
        val numSegments = (points.size - 1) / 3
        for (i in 0 until numSegments) getPointsOnBezierCurveWithSplitting(points, i * 3, tolerance, newPoints)
        if (distance > 0) return simplifyPoints(newPoints, 0, newPoints.size, distance, ArrayList())
        return newPoints
    }

    private fun flatness(points: List<P>, offset: Int): Double {
        val p1 = points[offset]; val p2 = points[offset + 1]; val p3 = points[offset + 2]; val p4 = points[offset + 3]
        var ux = 3 * p2[0] - 2 * p1[0] - p4[0]; ux *= ux
        var uy = 3 * p2[1] - 2 * p1[1] - p4[1]; uy *= uy
        var vx = 3 * p3[0] - 2 * p4[0] - p1[0]; vx *= vx
        var vy = 3 * p3[1] - 2 * p4[1] - p1[1]; vy *= vy
        if (ux < vx) ux = vx
        if (uy < vy) uy = vy
        return ux + uy
    }

    private fun lerp(a: P, b: P, t: Double) = p(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t)

    private fun getPointsOnBezierCurveWithSplitting(points: List<P>, offset: Int, tolerance: Double, out: MutableList<P>) {
        if (flatness(points, offset) < tolerance) {
            val p0 = points[offset]
            if (out.isNotEmpty()) {
                val last = out[out.size - 1]
                if (kotlin.math.hypot(last[0] - p0[0], last[1] - p0[1]) > 1) out.add(p0)
            } else {
                out.add(p0)
            }
            out.add(points[offset + 3])
        } else {
            val t = 0.5
            val p1 = points[offset]; val p2 = points[offset + 1]; val p3 = points[offset + 2]; val p4 = points[offset + 3]
            val q1 = lerp(p1, p2, t); val q2 = lerp(p2, p3, t); val q3 = lerp(p3, p4, t)
            val r1 = lerp(q1, q2, t); val r2 = lerp(q2, q3, t)
            val red = lerp(r1, r2, t)
            getPointsOnBezierCurveWithSplitting(listOf(p1, q1, r1, red), 0, tolerance, out)
            getPointsOnBezierCurveWithSplitting(listOf(red, r2, q3, p4), 0, tolerance, out)
        }
    }

    private fun distanceToSegmentSq(pt: P, v: P, w: P): Double {
        val l2 = (v[0] - w[0]).pow(2) + (v[1] - w[1]).pow(2)
        if (l2 == 0.0) return (pt[0] - v[0]).pow(2) + (pt[1] - v[1]).pow(2)
        var t = ((pt[0] - v[0]) * (w[0] - v[0]) + (pt[1] - v[1]) * (w[1] - v[1])) / l2
        t = max(0.0, kotlin.math.min(1.0, t))
        val l = lerp(v, w, t)
        return (pt[0] - l[0]).pow(2) + (pt[1] - l[1]).pow(2)
    }

    fun simplifyPoints(points: List<P>, start: Int, end: Int, epsilon: Double, out: MutableList<P>): List<P> {
        val s = points[start]
        val e = points[end - 1]
        var maxDistSq = 0.0
        var maxNdx = 1
        for (i in start + 1 until end - 1) {
            val d = distanceToSegmentSq(points[i], s, e)
            if (d > maxDistSq) { maxDistSq = d; maxNdx = i }
        }
        if (sqrt(maxDistSq) > epsilon) {
            simplifyPoints(points, start, maxNdx + 1, epsilon, out)
            simplifyPoints(points, maxNdx, end, epsilon, out)
        } else {
            if (out.isEmpty()) out.add(s)
            out.add(e)
        }
        return out
    }

    private fun pointsOnPath(segments: List<PathSegment>, tolerance: Double, distance: Double): List<List<P>> {
        val sets = ArrayList<List<P>>()
        var currentPoints = ArrayList<P>()
        var start = p(0.0, 0.0)
        var pendingCurve = ArrayList<P>()
        fun appendPendingCurve() {
            if (pendingCurve.size >= 4) currentPoints.addAll(pointsOnBezierCurves(pendingCurve, tolerance))
            pendingCurve = ArrayList()
        }
        fun appendPendingPoints() {
            appendPendingCurve()
            if (currentPoints.isNotEmpty()) { sets.add(currentPoints); currentPoints = ArrayList() }
        }
        for (s in segments) {
            val d = s.data
            when (s.key) {
                'M' -> { appendPendingPoints(); start = p(d[0], d[1]); currentPoints.add(start) }
                'L' -> { appendPendingCurve(); currentPoints.add(p(d[0], d[1])) }
                'C' -> {
                    if (pendingCurve.isEmpty()) {
                        val lastPoint = if (currentPoints.isNotEmpty()) currentPoints[currentPoints.size - 1] else start
                        pendingCurve.add(p(lastPoint[0], lastPoint[1]))
                    }
                    pendingCurve.add(p(d[0], d[1])); pendingCurve.add(p(d[2], d[3])); pendingCurve.add(p(d[4], d[5]))
                }
                'Z' -> { appendPendingCurve(); currentPoints.add(p(start[0], start[1])) }
            }
        }
        appendPendingPoints()
        if (distance == 0.0) return sets
        return sets.mapNotNull { set -> simplifyPoints(set, 0, set.size, distance, ArrayList()).takeIf { it.isNotEmpty() } }
    }

    /** path-data-parser `normalize`, limited to absolute M, L, Q, C, Z. */
    private fun normalize(segments: List<PathSegment>): List<PathSegment> {
        val out = ArrayList<PathSegment>()
        var cx = 0.0; var cy = 0.0
        var subx = 0.0; var suby = 0.0
        for (s in segments) {
            val d = s.data
            when (s.key) {
                'M' -> { out.add(PathSegment('M', d.copyOf())); cx = d[0]; cy = d[1]; subx = d[0]; suby = d[1] }
                'L' -> { out.add(PathSegment('L', d.copyOf())); cx = d[0]; cy = d[1] }
                'C' -> { out.add(PathSegment('C', d.copyOf())); cx = d[4]; cy = d[5] }
                'Q' -> {
                    val (x1, y1, x, y) = d
                    val cx1 = cx + 2 * (x1 - cx) / 3
                    val cy1 = cy + 2 * (y1 - cy) / 3
                    val cx2 = x + 2 * (x1 - x) / 3
                    val cy2 = y + 2 * (y1 - y) / 3
                    out.add(PathSegment('C', doubleArrayOf(cx1, cy1, cx2, cy2, x, y)))
                    cx = x; cy = y
                }
                'Z' -> { out.add(PathSegment('Z', DoubleArray(0))); cx = subx; cy = suby }
            }
        }
        return out
    }
}

class PathSegment(val key: Char, val data: DoubleArray)

/** JavaScript Math.round: halves go up. */
fun jsRound(v: Double): Double = kotlin.math.floor(v + 0.5)

private fun jsMod(a: Double, b: Double): Double = a % b

@Suppress("unused")
private fun unusedRound(v: Double) = round(v)
