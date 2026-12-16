package dev.martinvergara.pizarra.render

import dev.martinvergara.pizarra.scene.Element
import dev.martinvergara.pizarra.scene.ElementType
import dev.martinvergara.pizarra.scene.RoundnessType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * What to draw for one element, in the element's local frame (origin at element.x/y, unrotated).
 * Mirrors Excalidraw's `_generateElementShape` so the result matches Obsidian.
 */
class ElementShape(
    val drawables: List<Drawable>,
    /** Filled outline for freedraw strokes (perfect-freehand). */
    val freedrawOutline: List<P>? = null,
)

object ShapeBuilder {
    private const val DEFAULT_PROPORTIONAL_RADIUS = 0.25
    private const val DEFAULT_ADAPTIVE_RADIUS = 32.0
    private const val LINE_CONFIRM_THRESHOLD = 8.0

    fun build(e: Element, canvasBackground: String = "#ffffff"): ElementShape = when (e.type) {
        ElementType.RECTANGLE -> {
            val o = roughOptions(e, continuousPath = e.roundness != null)
            if (e.roundness != null) {
                val w = e.width
                val h = e.height
                val r = cornerRadius(min(w, h), e)
                ElementShape(listOf(Rough.path(roundedRect(w, h, r), o)))
            } else {
                ElementShape(listOf(Rough.rectangle(0.0, 0.0, e.width, e.height, o)))
            }
        }
        ElementType.DIAMOND -> {
            val (topX, topY, rightX, rightY, bottomX, bottomY, leftX, leftY) = diamondPoints(e)
            if (e.roundness != null) {
                val vr = cornerRadius(abs(topX - leftX), e)
                val hr = cornerRadius(abs(rightY - topY), e)
                val segs = listOf(
                    PathSegment('M', doubleArrayOf(topX + vr, topY + hr)),
                    PathSegment('L', doubleArrayOf(rightX - vr, rightY - hr)),
                    PathSegment('C', doubleArrayOf(rightX, rightY, rightX, rightY, rightX - vr, rightY + hr)),
                    PathSegment('L', doubleArrayOf(bottomX + vr, bottomY - hr)),
                    PathSegment('C', doubleArrayOf(bottomX, bottomY, bottomX, bottomY, bottomX - vr, bottomY - hr)),
                    PathSegment('L', doubleArrayOf(leftX + vr, leftY + hr)),
                    PathSegment('C', doubleArrayOf(leftX, leftY, leftX, leftY, leftX + vr, leftY - hr)),
                    PathSegment('L', doubleArrayOf(topX - vr, topY + hr)),
                    PathSegment('C', doubleArrayOf(topX, topY, topX, topY, topX + vr, topY + hr)),
                )
                ElementShape(listOf(Rough.path(segs, roughOptions(e, continuousPath = true))))
            } else {
                ElementShape(listOf(Rough.polygon(listOf(doubleArrayOf(topX, topY), doubleArrayOf(rightX, rightY), doubleArrayOf(bottomX, bottomY), doubleArrayOf(leftX, leftY)), roughOptions(e))))
            }
        }
        ElementType.ELLIPSE -> ElementShape(listOf(Rough.ellipse(e.width / 2, e.height / 2, e.width, e.height, roughOptions(e))))
        ElementType.LINE, ElementType.ARROW -> {
            val o = roughOptions(e)
            val points = (e.points.ifEmpty { listOf(dev.martinvergara.pizarra.scene.Vec(0.0, 0.0)) }).map { doubleArrayOf(it.x, it.y) }
            val shapes = ArrayList<Drawable>()
            shapes.add(
                when {
                    e.roundness == null && o.fill != null -> Rough.polygon(points, o)
                    e.roundness == null -> Rough.linearPath(points, o)
                    else -> Rough.curve(points, o)
                },
            )
            if (e.type == ElementType.ARROW) {
                e.startArrowhead?.let { shapes.addAll(arrowheadShapes(e, shapes, "start", it, o, canvasBackground)) }
                e.endArrowhead?.let { shapes.addAll(arrowheadShapes(e, shapes, "end", it, o, canvasBackground)) }
            }
            ElementShape(shapes)
        }
        ElementType.FREEDRAW -> {
            val input = when {
                e.points.isEmpty() -> listOf(doubleArrayOf(0.0, 0.0, 0.5))
                e.simulatePressure -> e.points.map { doubleArrayOf(it.x, it.y) }
                else -> e.points.mapIndexed { i, p -> doubleArrayOf(p.x, p.y, e.pressures.getOrElse(i) { 0.5f }.toDouble()) }
            }
            val outline = Freehand.getStroke(input, Freehand.excalidrawOptions(e.strokeWidth, e.simulatePressure, e.hasLastCommittedPoint))
            val fill = if (isPathALoop(e) && e.backgroundColor != "transparent") {
                val simplified = Rough.simplifyPoints(e.points.map { doubleArrayOf(it.x, it.y) }, 0, e.points.size, 0.75, ArrayList())
                listOf(Rough.curve(simplified, roughOptions(e).apply { stroke = "none" }))
            } else emptyList()
            ElementShape(fill, outline)
        }
        else -> ElementShape(emptyList())
    }

    fun roughOptions(e: Element, continuousPath: Boolean = false): RoughOptions {
        val o = RoughOptions(
            seed = e.seed,
            strokeLineDash = when (e.strokeStyle) {
                "dashed" -> doubleArrayOf(8.0, 8 + e.strokeWidth)
                "dotted" -> doubleArrayOf(1.5, 6 + e.strokeWidth)
                else -> null
            },
            disableMultiStroke = e.strokeStyle != "solid",
            strokeWidth = if (e.strokeStyle != "solid") e.strokeWidth + 0.5 else e.strokeWidth,
            fillWeight = e.strokeWidth / 2,
            hachureGap = e.strokeWidth * 4,
            roughness = adjustRoughness(e),
            stroke = e.strokeColor,
            preserveVertices = continuousPath || e.roughness < 2,
        )
        when (e.type) {
            ElementType.RECTANGLE, ElementType.DIAMOND, ElementType.ELLIPSE -> {
                o.fillStyle = e.fillStyle
                o.fill = e.backgroundColor.takeUnless { isTransparent(it) }
                if (e.type == ElementType.ELLIPSE) o.curveFitting = 1.0
            }
            ElementType.LINE, ElementType.FREEDRAW -> if (isPathALoop(e)) {
                o.fillStyle = e.fillStyle
                o.fill = e.backgroundColor.takeUnless { it == "transparent" }
            }
        }
        return o
    }

    private fun canChangeRoundness(type: String) = type == ElementType.RECTANGLE || type == ElementType.LINE || type == ElementType.DIAMOND || type == ElementType.IMAGE

    fun adjustRoughness(e: Element): Double {
        val maxSize = max(e.width, e.height)
        val minSize = min(e.width, e.height)
        if ((minSize >= 20 && maxSize >= 50) || (minSize >= 15 && e.roundness != null && canChangeRoundness(e.type)) || (e.isLinear && maxSize >= 50)) {
            return e.roughness
        }
        return min(e.roughness / (if (maxSize < 10) 3 else 2), 2.5)
    }

    fun isTransparent(color: String): Boolean {
        val c = color.lowercase()
        return c == "transparent" || (c.length == 5 && c.startsWith("#") && c[4] == '0') || (c.length == 9 && c.startsWith("#") && c.endsWith("00"))
    }

    fun isPathALoop(e: Element): Boolean {
        if (e.points.size >= 3) {
            val first = e.points.first()
            val last = e.points.last()
            return hypot(first.x - last.x, first.y - last.y) <= LINE_CONFIRM_THRESHOLD
        }
        return false
    }

    fun cornerRadius(x: Double, e: Element): Double {
        val r = e.roundness ?: return 0.0
        return when (r.type) {
            RoundnessType.PROPORTIONAL, RoundnessType.LEGACY -> x * DEFAULT_PROPORTIONAL_RADIUS
            RoundnessType.ADAPTIVE -> {
                val fixed = r.value ?: DEFAULT_ADAPTIVE_RADIUS
                if (x <= fixed / DEFAULT_PROPORTIONAL_RADIUS) x * DEFAULT_PROPORTIONAL_RADIUS else fixed
            }
            else -> 0.0
        }
    }

    fun roundedRect(w: Double, h: Double, r: Double) = listOf(
        PathSegment('M', doubleArrayOf(r, 0.0)),
        PathSegment('L', doubleArrayOf(w - r, 0.0)),
        PathSegment('Q', doubleArrayOf(w, 0.0, w, r)),
        PathSegment('L', doubleArrayOf(w, h - r)),
        PathSegment('Q', doubleArrayOf(w, h, w - r, h)),
        PathSegment('L', doubleArrayOf(r, h)),
        PathSegment('Q', doubleArrayOf(0.0, h, 0.0, h - r)),
        PathSegment('L', doubleArrayOf(0.0, r)),
        PathSegment('Q', doubleArrayOf(0.0, 0.0, r, 0.0)),
    )

    data class DiamondPoints(
        val topX: Double, val topY: Double, val rightX: Double, val rightY: Double,
        val bottomX: Double, val bottomY: Double, val leftX: Double, val leftY: Double,
    )

    fun diamondPoints(e: Element): DiamondPoints {
        val topX = floor(e.width / 2) + 1
        val rightY = floor(e.height / 2) + 1
        return DiamondPoints(topX, 0.0, e.width, rightY, topX, e.height, 0.0, rightY)
    }

    // ---- arrowheads ----

    private fun arrowheadSize(arrowhead: String) = when (arrowhead) {
        "arrow" -> 25.0
        "diamond", "diamond_outline" -> 12.0
        "crowfoot_many", "crowfoot_one", "crowfoot_one_or_many" -> 20.0
        else -> 15.0
    }

    private fun arrowheadAngle(arrowhead: String) = when (arrowhead) {
        "bar" -> 90.0
        "arrow" -> 20.0
        else -> 25.0
    }

    private fun rotatePoint(px: Double, py: Double, cx: Double, cy: Double, angle: Double): P {
        val c = cos(angle)
        val s = sin(angle)
        return doubleArrayOf((px - cx) * c - (py - cy) * s + cx, (px - cx) * s + (py - cy) * c + cy)
    }

    private fun arrowheadPoints(e: Element, shape: List<Drawable>, position: String, arrowhead: String): DoubleArray? {
        if (shape.isEmpty()) return null
        val ops = shape[0].sets.firstOrNull { it.type == OpSetType.Path }?.ops ?: return null
        if (ops.isEmpty()) return null
        val index = if (position == "start") 1 else ops.size - 1
        if (index <= 0 || index >= ops.size) return null
        val data = ops[index].data
        if (data.size != 6) return null
        val p3 = doubleArrayOf(data[4], data[5])
        val p2 = doubleArrayOf(data[2], data[3])
        val p1 = doubleArrayOf(data[0], data[1])
        val prevOp = ops[index - 1]
        val p0 = when (prevOp.op) {
            OpType.Move -> prevOp.data
            OpType.BCurveTo -> doubleArrayOf(prevOp.data[4], prevOp.data[5])
            else -> doubleArrayOf(0.0, 0.0)
        }
        fun equation(t: Double, idx: Int) = (1 - t).pow(3) * p3[idx] + 3 * t * (1 - t).pow(2) * p2[idx] + 3 * t.pow(2) * (1 - t) * p1[idx] + p0[idx] * t.pow(3)
        val (x2, y2) = if (position == "start") p0 else p3
        val x1 = equation(0.3, 0)
        val y1 = equation(0.3, 1)
        val distance = hypot(x2 - x1, y2 - y1)
        val nx = (x2 - x1) / distance
        val ny = (y2 - y1) / distance
        val size = arrowheadSize(arrowhead)
        val pts = e.points
        val (cx, cy) = if (position == "end") pts.last().let { it.x to it.y } else pts.first().let { it.x to it.y }
        val (px, py) = if (pts.size > 1) (if (position == "end") pts[pts.size - 2] else pts[1]).let { it.x to it.y } else 0.0 to 0.0
        val length = hypot(cx - px, cy - py)
        val lengthMultiplier = if (arrowhead == "diamond" || arrowhead == "diamond_outline") 0.25 else 0.5
        val minSize = min(size, length * lengthMultiplier)
        val xs = x2 - nx * minSize
        val ys = y2 - ny * minSize
        if (arrowhead == "dot" || arrowhead == "circle" || arrowhead == "circle_outline") {
            val diameter = hypot(ys - y2, xs - x2) + e.strokeWidth - 2
            return doubleArrayOf(x2, y2, diameter)
        }
        val angle = arrowheadAngle(arrowhead)
        if (arrowhead == "crowfoot_many" || arrowhead == "crowfoot_one_or_many") {
            val a = rotatePoint(x2, y2, xs, ys, Math.toRadians(-angle))
            val b = rotatePoint(x2, y2, xs, ys, Math.toRadians(angle))
            return doubleArrayOf(xs, ys, a[0], a[1], b[0], b[1])
        }
        val p3r = rotatePoint(xs, ys, x2, y2, -angle * PI / 180)
        val p4r = rotatePoint(xs, ys, x2, y2, Math.toRadians(angle))
        if (arrowhead == "diamond" || arrowhead == "diamond_outline") {
            val o = if (position == "start") {
                val (qx, qy) = if (pts.size > 1) pts[1].let { it.x to it.y } else 0.0 to 0.0
                rotatePoint(x2 + minSize * 2, y2, x2, y2, atan2(qy - y2, qx - x2))
            } else {
                val (qx, qy) = if (pts.size > 1) pts[pts.size - 2].let { it.x to it.y } else 0.0 to 0.0
                rotatePoint(x2 - minSize * 2, y2, x2, y2, atan2(y2 - qy, x2 - qx))
            }
            return doubleArrayOf(x2, y2, p3r[0], p3r[1], o[0], o[1], p4r[0], p4r[1])
        }
        return doubleArrayOf(x2, y2, p3r[0], p3r[1], p4r[0], p4r[1])
    }

    private fun arrowheadShapes(e: Element, shape: List<Drawable>, position: String, arrowhead: String, options: RoughOptions, background: String): List<Drawable> {
        val pts = arrowheadPoints(e, shape, position, arrowhead) ?: return emptyList()
        return when (arrowhead) {
            "dot", "circle", "circle_outline" -> {
                options.strokeLineDash = null
                listOf(Rough.circle(pts[0], pts[1], pts[2], options.copy(
                    fill = if (arrowhead == "circle_outline") background else e.strokeColor,
                    fillStyle = "solid", stroke = e.strokeColor, roughness = min(0.5, options.roughness),
                )))
            }
            "triangle", "triangle_outline" -> {
                options.strokeLineDash = null
                listOf(Rough.polygon(
                    listOf(doubleArrayOf(pts[0], pts[1]), doubleArrayOf(pts[2], pts[3]), doubleArrayOf(pts[4], pts[5]), doubleArrayOf(pts[0], pts[1])),
                    options.copy(fill = if (arrowhead == "triangle_outline") background else e.strokeColor, fillStyle = "solid", roughness = min(1.0, options.roughness)),
                ))
            }
            "diamond", "diamond_outline" -> {
                options.strokeLineDash = null
                listOf(Rough.polygon(
                    listOf(doubleArrayOf(pts[0], pts[1]), doubleArrayOf(pts[2], pts[3]), doubleArrayOf(pts[4], pts[5]), doubleArrayOf(pts[6], pts[7]), doubleArrayOf(pts[0], pts[1])),
                    options.copy(fill = if (arrowhead == "diamond_outline") background else e.strokeColor, fillStyle = "solid", roughness = min(1.0, options.roughness)),
                ))
            }
            "crowfoot_one" -> listOf(Rough.line(pts[2], pts[3], pts[4], pts[5], options))
            else -> {
                if (e.strokeStyle == "dotted") {
                    options.strokeLineDash = doubleArrayOf(1.5, 6 + e.strokeWidth - 1 - 1)
                } else {
                    options.strokeLineDash = null
                }
                options.roughness = min(1.0, options.roughness)
                val (x2, y2, x3, y3, x4, y4) = pts.toList()
                val out = mutableListOf(Rough.line(x3, y3, x2, y2, options), Rough.line(x4, y4, x2, y2, options))
                if (arrowhead == "crowfoot_one_or_many") {
                    arrowheadPoints(e, shape, position, "crowfoot_one")?.let { c -> out.add(Rough.line(c[2], c[3], c[4], c[5], options)) }
                }
                out
            }
        }
    }
}

private operator fun <T> List<T>.component6(): T = this[5]
