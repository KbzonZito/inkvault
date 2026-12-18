/*
 * Port of perfect-freehand (https://github.com/steveruizok/perfect-freehand)
 * Copyright (c) 2021 Stephen Ruiz Ltd. MIT License; see the licenses screen in the app.
 */
package dev.martinvergara.pizarra.render

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Port of perfect-freehand 1.2 (MIT, Steve Ruiz), which Excalidraw uses to turn a freedraw
 * element's points and pressures into a filled outline.
 */
object Freehand {
    class Options(
        val size: Double = 16.0,
        val thinning: Double = 0.5,
        val smoothing: Double = 0.5,
        val streamline: Double = 0.5,
        val simulatePressure: Boolean = true,
        val easing: (Double) -> Double = { it },
        val last: Boolean = false,
    )

    /** Excalidraw's settings for a freedraw element. */
    fun excalidrawOptions(strokeWidth: Double, simulatePressure: Boolean, last: Boolean) = Options(
        size = strokeWidth * 4.25,
        thinning = 0.6,
        smoothing = 0.5,
        streamline = 0.5,
        simulatePressure = simulatePressure,
        easing = { t -> sin(t * PI / 2) },
        last = last,
    )

    private const val RATE_OF_PRESSURE_CHANGE = 0.275
    private const val FIXED_PI = PI + 0.0001
    private const val START_CAP_SEGMENTS = 13
    private const val END_CAP_SEGMENTS = 29
    private const val CORNER_CAP_SEGMENTS = 13
    private const val END_NOISE_THRESHOLD = 3.0
    private const val MIN_STREAMLINE_T = 0.15
    private const val STREAMLINE_T_RANGE = 0.85
    private const val MIN_RADIUS = 0.01
    private const val DEFAULT_FIRST_PRESSURE = 0.25
    private const val DEFAULT_PRESSURE = 0.5

    private class StrokePoint(val point: P, val pressure: Double, var vector: P, val distance: Double, val runningLength: Double)

    /** Points are (x, y, pressure); pressure < 0 means "none". Returns the outline polygon. */
    fun getStroke(points: List<DoubleArray>, o: Options): List<P> = outline(strokePoints(points, o), o)

    private fun add(a: P, b: P) = doubleArrayOf(a[0] + b[0], a[1] + b[1])
    private fun sub(a: P, b: P) = doubleArrayOf(a[0] - b[0], a[1] - b[1])
    private fun mul(a: P, n: Double) = doubleArrayOf(a[0] * n, a[1] * n)
    private fun per(a: P) = doubleArrayOf(a[1], -a[0])
    private fun neg(a: P) = doubleArrayOf(-a[0], -a[1])
    private fun dpr(a: P, b: P) = a[0] * b[0] + a[1] * b[1]
    private fun len(a: P) = hypot(a[0], a[1])
    private fun uni(a: P) = len(a).let { doubleArrayOf(a[0] / it, a[1] / it) }
    private fun dist(a: P, b: P) = hypot(a[1] - b[1], a[0] - b[0])
    private fun dist2(a: P, b: P) = (a[0] - b[0]).let { dx -> (a[1] - b[1]).let { dy -> dx * dx + dy * dy } }
    private fun lrp(a: P, b: P, t: Double) = add(a, mul(sub(b, a), t))
    private fun prj(a: P, b: P, c: Double) = add(a, mul(b, c))
    private fun rotAround(a: P, c: P, r: Double): P {
        val s = sin(r)
        val co = cos(r)
        val px = a[0] - c[0]
        val py = a[1] - c[1]
        return doubleArrayOf(px * co - py * s + c[0], px * s + py * co + c[1])
    }

    private fun isValidPressure(p: Double?) = p != null && p >= 0

    private fun strokePoints(input: List<DoubleArray>, o: Options): List<StrokePoint> {
        if (input.isEmpty()) return emptyList()
        val t = MIN_STREAMLINE_T + (1 - o.streamline) * STREAMLINE_T_RANGE
        var pts: List<DoubleArray> = input
        if (pts.size == 2) {
            val last = pts[1]
            val first = pts[0]
            pts = listOf(first) + (1 until 5).map { i -> lrp(first, last, i / 4.0) }
        }
        if (pts.size == 1) {
            val only = pts[0]
            pts = listOf(only, doubleArrayOf(only[0] + 1, only[1] + 1) + only.drop(2))
        }
        fun pressureOf(p: DoubleArray): Double? = if (p.size > 2) p[2] else null
        val out = ArrayList<StrokePoint>()
        out.add(StrokePoint(doubleArrayOf(pts[0][0], pts[0][1]), pressureOf(pts[0]).takeIf(::isValidPressure) ?: DEFAULT_FIRST_PRESSURE, doubleArrayOf(1.0, 1.0), 0.0, 0.0))
        var hasReachedMinimumLength = false
        var runningLength = 0.0
        var prev = out[0]
        val max = pts.size - 1
        for (i in 1 until pts.size) {
            val point = if (o.last && i == max) doubleArrayOf(pts[i][0], pts[i][1]) else lrp(prev.point, pts[i], t)
            if (prev.point[0] == point[0] && prev.point[1] == point[1]) continue
            val distance = dist(point, prev.point)
            runningLength += distance
            if (i < max && !hasReachedMinimumLength) {
                if (runningLength < o.size) continue
                hasReachedMinimumLength = true
            }
            prev = StrokePoint(point, pressureOf(pts[i]).takeIf(::isValidPressure) ?: DEFAULT_PRESSURE, uni(sub(prev.point, point)), distance, runningLength)
            out.add(prev)
        }
        out[0].vector = out.getOrNull(1)?.vector ?: doubleArrayOf(0.0, 0.0)
        return out
    }

    private fun simulate(prevPressure: Double, distance: Double, size: Double): Double {
        val sp = min(1.0, distance / size)
        val rp = min(1.0, 1 - sp)
        return min(1.0, prevPressure + (rp - prevPressure) * (sp * RATE_OF_PRESSURE_CHANGE))
    }

    private fun radiusFor(size: Double, thinning: Double, pressure: Double, easing: (Double) -> Double) =
        size * easing(0.5 - thinning * (0.5 - pressure))

    private fun outline(points: List<StrokePoint>, o: Options): List<P> {
        val size = o.size
        if (points.isEmpty() || size <= 0) return emptyList()
        val totalLength = points.last().runningLength
        val minDistance = (size * o.smoothing).pow(2)
        val leftPts = ArrayList<P>()
        val rightPts = ArrayList<P>()
        var prevPressure = points.take(10).fold(points[0].pressure) { acc, curr ->
            val pressure = if (o.simulatePressure) simulate(acc, curr.distance, size) else curr.pressure
            (acc + pressure) / 2
        }
        var radius = radiusFor(size, o.thinning, points.last().pressure, o.easing)
        var firstRadius: Double? = null
        var prevVector = points[0].vector
        var prevLeftPoint = points[0].point
        var prevRightPoint = prevLeftPoint
        var tempLeftPoint = prevLeftPoint
        var tempRightPoint = prevRightPoint
        var isPrevPointSharpCorner = false

        for (i in points.indices) {
            var pressure = points[i].pressure
            val point = points[i].point
            val vector = points[i].vector
            val distance = points[i].distance
            val runningLength = points[i].runningLength
            val isLastPoint = i == points.size - 1
            if (!isLastPoint && totalLength - runningLength < END_NOISE_THRESHOLD) continue

            if (o.thinning != 0.0) {
                if (o.simulatePressure) pressure = simulate(prevPressure, distance, size)
                radius = radiusFor(size, o.thinning, pressure, o.easing)
            } else {
                radius = size / 2
            }
            if (firstRadius == null) firstRadius = radius
            radius = max(MIN_RADIUS, radius) // no tapering in Excalidraw's settings

            val nextVector = (if (!isLastPoint) points[i + 1] else points[i]).vector
            val nextDpr = if (!isLastPoint) dpr(vector, nextVector) else 1.0
            val prevDpr = dpr(vector, prevVector)
            val isPointSharpCorner = prevDpr < 0 && !isPrevPointSharpCorner
            val isNextPointSharpCorner = nextDpr < 0

            if (isPointSharpCorner || isNextPointSharpCorner) {
                val offset = mul(per(prevVector), radius)
                val step = 1.0 / CORNER_CAP_SEGMENTS
                var t = 0.0
                while (t <= 1) {
                    tempLeftPoint = rotAround(sub(point, offset), point, FIXED_PI * t)
                    leftPts.add(tempLeftPoint)
                    tempRightPoint = rotAround(add(point, offset), point, FIXED_PI * -t)
                    rightPts.add(tempRightPoint)
                    t += step
                }
                prevLeftPoint = tempLeftPoint
                prevRightPoint = tempRightPoint
                if (isNextPointSharpCorner) isPrevPointSharpCorner = true
                continue
            }
            isPrevPointSharpCorner = false

            if (isLastPoint) {
                val offset = mul(per(vector), radius)
                leftPts.add(sub(point, offset))
                rightPts.add(add(point, offset))
                continue
            }

            val offset = mul(per(lrp(nextVector, vector, nextDpr)), radius)
            tempLeftPoint = sub(point, offset)
            if (i <= 1 || dist2(prevLeftPoint, tempLeftPoint) > minDistance) {
                leftPts.add(tempLeftPoint)
                prevLeftPoint = tempLeftPoint
            }
            tempRightPoint = add(point, offset)
            if (i <= 1 || dist2(prevRightPoint, tempRightPoint) > minDistance) {
                rightPts.add(tempRightPoint)
                prevRightPoint = tempRightPoint
            }
            prevPressure = pressure
            prevVector = vector
        }

        val firstPoint = doubleArrayOf(points[0].point[0], points[0].point[1])
        val lastPoint = if (points.size > 1) doubleArrayOf(points.last().point[0], points.last().point[1]) else add(points[0].point, doubleArrayOf(1.0, 1.0))
        val startCap = ArrayList<P>()
        val endCap = ArrayList<P>()
        if (points.size == 1) {
            return drawDot(firstPoint, firstRadius ?: radius)
        }
        if (rightPts.isNotEmpty()) {
            val step = 1.0 / START_CAP_SEGMENTS
            var t = step
            while (t <= 1) { startCap.add(rotAround(rightPts[0], firstPoint, FIXED_PI * t)); t += step }
        }
        val direction = per(neg(points.last().vector))
        val start = prj(lastPoint, direction, radius)
        val step = 1.0 / END_CAP_SEGMENTS
        var t = step
        while (t < 1) { endCap.add(rotAround(start, lastPoint, FIXED_PI * 3 * t)); t += step }
        return leftPts + endCap + rightPts.reversed() + startCap
    }

    private fun drawDot(center: P, radius: Double): List<P> {
        val offsetPoint = add(center, doubleArrayOf(1.0, 1.0))
        val start = prj(center, uni(per(sub(center, offsetPoint))), -radius)
        val out = ArrayList<P>()
        val step = 1.0 / START_CAP_SEGMENTS
        var t = step
        while (t <= 1) { out.add(rotAround(start, center, FIXED_PI * 2 * t)); t += step }
        return out
    }
}
