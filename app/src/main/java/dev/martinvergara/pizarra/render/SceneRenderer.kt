package dev.martinvergara.pizarra.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import dev.martinvergara.pizarra.R
import dev.martinvergara.pizarra.settings.Paper
import dev.martinvergara.pizarra.scene.Element
import dev.martinvergara.pizarra.scene.ElementType
import dev.martinvergara.pizarra.scene.FontFamily
import dev.martinvergara.pizarra.scene.Roundness
import dev.martinvergara.pizarra.scene.Scene
import dev.martinvergara.pizarra.scene.Vec
import dev.martinvergara.pizarra.scene.rotatedBounds
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/** Typefaces for Excalidraw's font ids. Virgil and Excalifont ship with the app (OFL). */
class Fonts(context: Context) {
    private val excalifont = ResourcesCompat.getFont(context, R.font.excalifont) ?: Typeface.DEFAULT
    private val virgil = ResourcesCompat.getFont(context, R.font.virgil) ?: Typeface.DEFAULT

    fun typeface(family: Int): Typeface = when (family) {
        FontFamily.EXCALIFONT -> excalifont
        FontFamily.VIRGIL -> virgil
        FontFamily.CASCADIA -> Typeface.MONOSPACE
        FontFamily.COMIC_SHANNS -> Typeface.create("casual", Typeface.NORMAL)
        FontFamily.LILITA -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        else -> Typeface.SANS_SERIF
    }

    companion object {
        /** unitsPerEm, ascender, descender, from Excalidraw's FONT_METADATA. */
        fun metrics(family: Int): Triple<Double, Double, Double> = when (family) {
            FontFamily.EXCALIFONT, FontFamily.VIRGIL -> Triple(1000.0, 886.0, -374.0)
            FontFamily.HELVETICA -> Triple(2048.0, 1577.0, -471.0)
            FontFamily.CASCADIA -> Triple(2048.0, 1900.0, -480.0)
            FontFamily.NUNITO -> Triple(1000.0, 1011.0, -353.0)
            FontFamily.LIBERATION_SANS -> Triple(2048.0, 1854.0, -434.0)
            FontFamily.COMIC_SHANNS -> Triple(1000.0, 750.0, -250.0)
            FontFamily.LILITA -> Triple(1000.0, 923.0, -220.0)
            else -> Triple(1000.0, 886.0, -374.0)
        }

        /** Distance from a line's top to its baseline, as Excalidraw's `getVerticalOffset`. */
        fun verticalOffset(family: Int, fontSize: Double, lineHeightPx: Double): Double {
            val (upm, asc, desc) = metrics(family)
            val a = fontSize * asc / upm
            val d = fontSize * desc / upm
            return a + (lineHeightPx - a + d) / 2
        }
    }
}

/** Gives the bitmap for an image element's fileId (from the vault or an embedded dataURL). */
fun interface ImageSource {
    fun bitmap(fileId: String): Bitmap?
}

/**
 * Draws a [Scene] on an Android canvas the way Excalidraw draws it. Built shapes are cached per
 * element and only rebuilt when something that changes their look changes.
 */
class SceneRenderer(private val fonts: Fonts) {
    var dark = false
        set(value) {
            if (field != value) { field = value; cache.clear() }
        }
    /**
     * The paper to show plain drawings on, or null for the file's own white (exports). Only what
     * is on screen changes: nothing here is written to the drawing.
     */
    var paper: Paper? = null
        set(value) {
            if (field != value) { field = value; cache.clear() }
        }
    /** Leave the background out (gallery thumbnails: the card brings the paper). */
    var transparent = false
    var images: ImageSource = ImageSource { null }

    private class Built(val key: Any, val paths: List<Pair<Path, Paint>>)

    private val cache = HashMap<String, Built>()
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val placeholderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    fun color(css: String?): Int {
        val c = Colors.parse(css)
        return if (dark) Colors.darken(c) else c
    }

    /**
     * Color of strokes and text. On night papers, the ones that would get lost (orange on
     * blueprint) are lightened just enough to be seen.
     */
    fun strokeColor(css: String?): Int {
        val c = color(css)
        return if (dark && paper != null && (c ushr 24) != 0) Contrast.ensure(c, NIGHT_SHEETS, 3.0, 0xFFFFFFFF.toInt()) else c
    }

    /** Color of a pen stroke: highlighters glow on night papers instead of turning brown. */
    fun penColor(css: String?, opacity: Double): Int =
        if (dark && paper != null && opacity <= HIGHLIGHT) Contrast.glow(Colors.parse(css)) else strokeColor(css)

    /** How opaque a pen stroke looks here, 0 to 1: highlighters need a little more on night paper. */
    fun penOpacity(opacity: Double): Double =
        (opacity / 100.0) * if (dark && paper != null && opacity <= HIGHLIGHT) 1.25 else 1.0

    /** The drawing has no background color of its own, so it shows on the user's paper. */
    fun isPlain(scene: Scene): Boolean {
        val css = (scene.appState["viewBackgroundColor"] as? JsonPrimitive)?.content ?: return true
        return Colors.parse(css) == 0xFFFFFFFF.toInt()
    }

    fun background(scene: Scene): Int {
        val p = paper
        if (isPlain(scene)) {
            if (transparent) return 0
            if (p != null) return p.sheet
        }
        return color((scene.appState["viewBackgroundColor"] as? JsonPrimitive)?.content ?: "#ffffff")
    }

    /** Forget cached shapes for elements no longer in the scene. */
    fun trim(scene: Scene) {
        if (cache.size > scene.elements.size + 64) {
            val ids = scene.elements.mapTo(HashSet()) { it.id }
            cache.keys.retainAll(ids)
        }
    }

    /**
     * Draws visible elements. [visibleArea] in scene coordinates skips what is off screen;
     * [skip] hides elements being edited (e.g. text under the text field).
     */
    fun draw(
        canvas: Canvas,
        scene: Scene,
        visibleArea: android.graphics.RectF? = null,
        skip: Set<String> = emptySet(),
        dimmed: Set<String> = emptySet(),
    ) {
        val byId = if (scene.elements.any { it.containerId != null }) scene.elements.associateBy { it.id } else emptyMap()
        for (e in scene.elements) {
            if (e.isDeleted || e.id in skip) continue
            if (visibleArea != null) {
                val b = rotatedBounds(e).inflate(e.strokeWidth * 4 + 20)
                if (b.maxX < visibleArea.left || b.minX > visibleArea.right || b.maxY < visibleArea.top || b.minY > visibleArea.bottom) continue
            }
            val container = e.containerId?.let { byId[it] }
            drawElement(canvas, e, if (e.id in dimmed) 0.3f else 1f, container)
        }
    }

    /** Canvas color behind arrow labels, so the arrow does not run through the words. */
    var labelBackground: Int = 0xFFFFFFFF.toInt()
        set(value) {
            // Hollow arrowheads are filled with it
            if (field != value) { field = value; cache.clear() }
        }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clear = PorterDuffXfermode(PorterDuff.Mode.CLEAR)

    fun drawElement(canvas: Canvas, e: Element, alphaFactor: Float = 1f, container: Element? = null) {
        val opacity = (if (e.isFreedraw) penOpacity(e.opacity) else e.opacity / 100.0).toFloat().coerceIn(0f, 1f) * alphaFactor
        if (opacity <= 0f) return
        val c = e.center()
        canvas.save()
        val angle = if (container != null && e.containerId != null && e.angle == 0.0) container.angle else e.angle
        if (angle != 0.0) {
            val rc = if (container != null && e.angle == 0.0) container.center() else c
            canvas.rotate(Math.toDegrees(angle).toFloat(), rc.x.toFloat(), rc.y.toFloat())
        }
        canvas.translate(e.x.toFloat(), e.y.toFloat())
        val layered = opacity < 1f
        if (layered) canvas.saveLayerAlpha(null, (opacity * 255).toInt())
        when (e.type) {
            ElementType.TEXT -> {
                if (container != null && container.isLinear) {
                    labelPaint.color = labelBackground
                    labelPaint.xfermode = if (labelBackground == 0) clear else null
                    val pad = 4f
                    canvas.drawRoundRect(-pad, -pad, e.width.toFloat() + pad, e.height.toFloat() + pad, 6f, 6f, labelPaint)
                }
                drawText(canvas, e)
            }
            ElementType.IMAGE -> drawImage(canvas, e)
            ElementType.RECTANGLE, ElementType.ELLIPSE, ElementType.DIAMOND, ElementType.LINE, ElementType.ARROW, ElementType.FREEDRAW -> {
                for ((path, paint) in built(e).paths) canvas.drawPath(path, paint)
            }
            else -> drawPlaceholder(canvas, e)
        }
        if (layered) canvas.restore()
        canvas.restore()
    }

    private data class ShapeKey(
        val type: String, val w: Double, val h: Double, val points: List<Vec>, val pressures: List<Float>,
        val stroke: String, val bg: String, val fill: String, val sw: Double, val style: String, val rough: Double,
        val seed: Int, val roundness: Roundness?, val sa: String?, val ea: String?, val sim: Boolean, val last: Boolean, val highlight: Boolean,
    )

    private fun keyOf(e: Element) = ShapeKey(
        e.type, e.width, e.height, e.points, e.pressures, e.strokeColor, e.backgroundColor, e.fillStyle, e.strokeWidth,
        e.strokeStyle, e.roughness, e.seed, e.roundness, e.startArrowhead, e.endArrowhead, e.simulatePressure, e.hasLastCommittedPoint, e.isFreedraw && e.opacity <= HIGHLIGHT,
    )

    private fun built(e: Element): Built {
        val key = keyOf(e)
        cache[e.id]?.let { if (it.key == key) return it }
        val b = Built(key, buildPaths(e))
        cache[e.id] = b
        return b
    }

    private fun buildPaths(e: Element): List<Pair<Path, Paint>> {
        val shape = ShapeBuilder.build(e, CANVAS)
        val out = ArrayList<Pair<Path, Paint>>()
        // Freedraw: a closed loop gets its rough fill first, then the stroke outline
        for (d in shape.drawables) out.addAll(drawablePaths(d))
        shape.freedrawOutline?.let { outline ->
            if (outline.isNotEmpty()) {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = penColor(e.strokeColor, e.opacity) }
                out.add(freedrawPath(outline) to paint)
            }
        }
        return out
    }

    private fun drawablePaths(d: Drawable): List<Pair<Path, Paint>> {
        val o = d.options
        val out = ArrayList<Pair<Path, Paint>>()
        for (set in d.sets) {
            val path = opsToPath(set.ops)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            when (set.type) {
                OpSetType.Path -> {
                    if (o.stroke == "none") continue
                    paint.style = Paint.Style.STROKE
                    paint.color = strokeColor(o.stroke)
                    paint.strokeWidth = o.strokeWidth.toFloat()
                    o.strokeLineDash?.let { dash -> paint.pathEffect = DashPathEffect(dash.map { it.toFloat() }.toFloatArray(), 0f) }
                }
                OpSetType.FillPath -> {
                    paint.style = Paint.Style.FILL
                    if (o.fill == CANVAS) {
                        paint.color = labelBackground
                        if (labelBackground == 0) paint.xfermode = clear
                    } else paint.color = color(o.fill)
                    path.fillType = if (d.shape == "curve" || d.shape == "polygon" || d.shape == "path") Path.FillType.EVEN_ODD else Path.FillType.WINDING
                }
                OpSetType.FillSketch -> {
                    paint.style = Paint.Style.STROKE
                    paint.color = color(o.fill)
                    var fw = o.fillWeight
                    if (fw < 0) fw = o.strokeWidth / 2
                    paint.strokeWidth = fw.toFloat()
                }
            }
            out.add(path to paint)
        }
        return out
    }

    companion object {
        /** Stands for "whatever is behind the drawing" as a fill color. */
        private const val CANVAS = "canvas"
        /** Pen strokes this see-through are highlighters. */
        private const val HIGHLIGHT = 60.0
        private val NIGHT_SHEETS = Paper.nights.map { it.sheet }

        fun opsToPath(ops: List<Op>): Path {
            val path = Path()
            for (op in ops) {
                val d = op.data
                when (op.op) {
                    OpType.Move -> path.moveTo(d[0].toFloat(), d[1].toFloat())
                    OpType.BCurveTo -> path.cubicTo(d[0].toFloat(), d[1].toFloat(), d[2].toFloat(), d[3].toFloat(), d[4].toFloat(), d[5].toFloat())
                    OpType.LineTo -> path.lineTo(d[0].toFloat(), d[1].toFloat())
                }
            }
            return path
        }

        /** Excalidraw's `getSvgPathFromStroke`: quadratic curves through the outline's midpoints. */
        fun freedrawPath(points: List<P>): Path {
            val path = Path()
            if (points.isEmpty()) return path
            path.moveTo(points[0][0].toFloat(), points[0][1].toFloat())
            for (i in points.indices) {
                val p0 = points[i]
                val p1 = points[(i + 1) % points.size]
                path.quadTo(p0[0].toFloat(), p0[1].toFloat(), ((p0[0] + p1[0]) / 2).toFloat(), ((p0[1] + p1[1]) / 2).toFloat())
            }
            path.close()
            return path
        }

        fun freedrawSvg(points: List<P>): String {
            if (points.isEmpty()) return ""
            val sb = StringBuilder("M ${f(points[0][0])} ${f(points[0][1])} Q")
            for (i in points.indices) {
                val p0 = points[i]
                val p1 = points[(i + 1) % points.size]
                sb.append(' ').append(f(p0[0])).append(' ').append(f(p0[1])).append(' ')
                    .append(f((p0[0] + p1[0]) / 2)).append(' ').append(f((p0[1] + p1[1]) / 2))
            }
            return sb.append(" Z").toString()
        }

        fun f(v: Double): String = if (v == Math.floor(v) && kotlin.math.abs(v) < 1e9) v.toLong().toString() else String.format(java.util.Locale.US, "%.2f", v)
    }

    fun textPaintFor(e: Element): Paint = textPaint.apply {
        typeface = fonts.typeface(e.fontFamily)
        textSize = e.fontSize.toFloat()
        color = strokeColor(e.strokeColor)
        textAlign = when (e.textAlign) {
            "center" -> Paint.Align.CENTER
            "right" -> Paint.Align.RIGHT
            else -> Paint.Align.LEFT
        }
    }

    private fun drawText(canvas: Canvas, e: Element) {
        val paint = textPaintFor(e)
        val lineHeightPx = e.fontSize * e.lineHeight
        val offset = Fonts.verticalOffset(e.fontFamily, e.fontSize, lineHeightPx)
        val x = when (e.textAlign) {
            "center" -> e.width / 2
            "right" -> e.width
            else -> 0.0
        }.toFloat()
        e.text.replace("\r\n", "\n").split('\n').forEachIndexed { i, line ->
            canvas.drawText(line, x, (i * lineHeightPx + offset).toFloat(), paint)
        }
    }

    private fun drawImage(canvas: Canvas, e: Element) {
        val bmp = e.fileId?.let { images.bitmap(it) }
        val rect = RectF(0f, 0f, e.width.toFloat(), e.height.toFloat())
        if (bmp == null) {
            placeholderPaint.color = color("#a0a0a0")
            placeholderPaint.strokeWidth = 1.5f
            placeholderPaint.pathEffect = DashPathEffect(floatArrayOf(6f, 6f), 0f)
            canvas.drawRect(rect, placeholderPaint)
            canvas.drawLine(0f, 0f, rect.right, rect.bottom, placeholderPaint)
            canvas.drawLine(rect.right, 0f, 0f, rect.bottom, placeholderPaint)
            return
        }
        val scale = (e.raw["scale"] as? JsonArray)?.map { (it as? JsonPrimitive)?.doubleOrNull ?: 1.0 }
        canvas.save()
        if (scale != null && scale.size == 2 && (scale[0] < 0 || scale[1] < 0)) {
            canvas.scale(if (scale[0] < 0) -1f else 1f, if (scale[1] < 0) -1f else 1f, rect.centerX(), rect.centerY())
        }
        bitmapPaint.colorFilter = if (dark) ColorMatrixColorFilter(Colors.darkMatrix) else null
        canvas.drawBitmap(bmp, null, rect, bitmapPaint)
        canvas.restore()
    }

    private fun drawPlaceholder(canvas: Canvas, e: Element) {
        val rect = RectF(0f, 0f, e.width.toFloat(), e.height.toFloat())
        placeholderPaint.color = color(if (e.type == "frame" || e.type == "magicframe") "#bbbbbb" else "#909090")
        placeholderPaint.strokeWidth = if (e.type == "frame") 1.5f else 1f
        placeholderPaint.pathEffect = if (e.type == "frame") null else DashPathEffect(floatArrayOf(8f, 6f), 0f)
        canvas.drawRoundRect(rect, 8f, 8f, placeholderPaint)
        val label = (e.raw["name"] as? JsonPrimitive)?.content ?: e.type.replaceFirstChar { it.uppercase() }
        textPaint.apply {
            typeface = Typeface.SANS_SERIF
            textSize = 14f
            color = color("#808080")
            textAlign = Paint.Align.LEFT
        }
        canvas.drawText(label, 0f, -6f, textPaint)
    }
}
