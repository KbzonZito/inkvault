package dev.martinvergara.pizarra.render

import dev.martinvergara.pizarra.settings.Paper
import dev.martinvergara.pizarra.settings.Pattern
import android.graphics.Paint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Base64
import dev.martinvergara.pizarra.scene.Element
import dev.martinvergara.pizarra.scene.ElementType
import dev.martinvergara.pizarra.scene.Scene
import java.io.ByteArrayOutputStream
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** PNG and SVG exports of a scene, framed to its content like Excalidraw's export. */
object Exporter {
    private const val PADDING = 10.0

    fun png(scene: Scene, renderer: SceneRenderer, scale: Float = 2f, maxSide: Int = 4096, transparent: Boolean = false, pattern: Pattern = Pattern.Plain): Bitmap? {
        val b = scene.bounds() ?: return null
        val w = b.width + PADDING * 2
        val h = b.height + PADDING * 2
        val k = min(scale.toDouble(), maxSide / max(w, h))
        val bitmap = Bitmap.createBitmap(max(1, ceil(w * k).toInt()), max(1, ceil(h * k).toInt()), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val background = if (transparent) 0 else renderer.background(scene)
        if (background != 0) canvas.drawColor(background)
        renderer.labelBackground = background
        canvas.scale(k.toFloat(), k.toFloat())
        canvas.translate((PADDING - b.minX).toFloat(), (PADDING - b.minY).toFloat())
        renderer.paper?.let { p -> if (pattern != Pattern.Plain && renderer.isPlain(scene)) drawPattern(canvas, pattern, p, b.minX - PADDING, b.minY - PADDING, b.maxX + PADDING, b.maxY + PADDING) }
        renderer.draw(canvas, scene)
        return bitmap
    }

    /** The paper's print, where the canvas shows it: every 20 units from the drawing's origin. */
    private fun drawPattern(canvas: Canvas, pattern: Pattern, paper: Paper, left: Double, top: Double, right: Double, bottom: Double) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (pattern == Pattern.Dots) paper.dot else paper.line; strokeWidth = 1f }
        // Very large drawings would be all print
        var step = 20.0
        while (max(right - left, bottom - top) / step > 300) step *= 5
        val xs = generateSequence(ceil(left / step) * step) { it + step }.takeWhile { it <= right }.map { it.toFloat() }.toList()
        val ys = generateSequence(ceil(top / step) * step) { it + step }.takeWhile { it <= bottom }.map { it.toFloat() }.toList()
        for (y in ys) if (pattern == Pattern.Dots) for (x in xs) canvas.drawCircle(x, y, 1.2f, paint) else canvas.drawLine(left.toFloat(), y, right.toFloat(), y, paint)
        if (pattern == Pattern.Grid) for (x in xs) canvas.drawLine(x, top.toFloat(), x, bottom.toFloat(), paint)
    }

    fun pngBytes(bitmap: Bitmap): ByteArray = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    /** Thumbnail for the gallery: fits the drawing into [size]×[size]. */
    fun thumbnail(scene: Scene, renderer: SceneRenderer, size: Int): Bitmap? {
        val b = scene.bounds() ?: return null
        val side = max(b.width, b.height) + PADDING * 2
        return png(scene, renderer, scale = (size / side).toFloat().coerceAtMost(2f), maxSide = size)
    }

    fun svg(scene: Scene, renderer: SceneRenderer, embedFonts: Map<Int, ByteArray> = emptyMap(), images: (String) -> ByteArray? = { null }): String {
        val b = scene.bounds() ?: return """<svg xmlns="http://www.w3.org/2000/svg" width="0" height="0"/>"""
        val w = b.width + PADDING * 2
        val h = b.height + PADDING * 2
        val dx = PADDING - b.minX
        val dy = PADDING - b.minY
        val f = SceneRenderer.Companion::f
        val sb = StringBuilder()
        sb.append("""<svg version="1.1" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${f(w)} ${f(h)}" width="${f(w)}" height="${f(h)}">""").append('\n')
        sb.append("<!-- svg-source:excalidraw -->\n")
        if (embedFonts.isNotEmpty()) {
            sb.append("<defs><style>")
            for ((family, bytes) in embedFonts) {
                sb.append("@font-face{font-family:\"${fontName(family)}\";src:url(data:font/ttf;base64,")
                    .append(Base64.encodeToString(bytes, Base64.NO_WRAP)).append(");}")
            }
            sb.append("</style></defs>\n")
        }
        sb.append("""<rect x="0" y="0" width="${f(w)}" height="${f(h)}" fill="${renderer.cssColor(renderer.background(scene))}"/>""").append('\n')
        val byId = scene.elements.associateBy { it.id }
        for (e in scene.visible) {
            val c = e.center()
            val container = e.containerId?.let { byId[it] }
            val angle = if (container != null && e.angle == 0.0) container.angle else e.angle
            val rc = if (container != null && e.angle == 0.0) container.center() else c
            val transform = buildString {
                append("translate(${f(e.x + dx)} ${f(e.y + dy)})")
                if (angle != 0.0) append(" rotate(${f(Math.toDegrees(angle))} ${f(rc.x - e.x)} ${f(rc.y - e.y)})")
            }
            val opacity = if (e.opacity < 100) """ opacity="${f(e.opacity / 100)}"""" else ""
            sb.append("""<g transform="$transform"$opacity>""")
            when (e.type) {
                ElementType.TEXT -> svgText(sb, e, renderer)
                ElementType.IMAGE -> {
                    val bytes = e.fileId?.let(images)
                    if (bytes != null) {
                        val mime = (scene.files[e.fileId] as? kotlinx.serialization.json.JsonObject)?.get("mimeType")
                            ?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content } ?: "image/png"
                        sb.append("""<image width="${f(e.width)}" height="${f(e.height)}" href="data:$mime;base64,${Base64.encodeToString(bytes, Base64.NO_WRAP)}"/>""")
                    }
                }
                else -> svgShape(sb, e, renderer)
            }
            sb.append("</g>\n")
        }
        sb.append("</svg>\n")
        return sb.toString()
    }

    private fun fontName(family: Int) = when (family) {
        dev.martinvergara.pizarra.scene.FontFamily.VIRGIL -> "Virgil"
        dev.martinvergara.pizarra.scene.FontFamily.EXCALIFONT -> "Excalifont"
        dev.martinvergara.pizarra.scene.FontFamily.CASCADIA -> "Cascadia"
        dev.martinvergara.pizarra.scene.FontFamily.NUNITO -> "Nunito"
        dev.martinvergara.pizarra.scene.FontFamily.LILITA -> "Lilita One"
        dev.martinvergara.pizarra.scene.FontFamily.COMIC_SHANNS -> "Comic Shanns"
        dev.martinvergara.pizarra.scene.FontFamily.LIBERATION_SANS -> "Liberation Sans"
        else -> "Helvetica"
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun svgText(sb: StringBuilder, e: Element, renderer: SceneRenderer) {
        val f = SceneRenderer.Companion::f
        val lineHeightPx = e.fontSize * e.lineHeight
        val offset = Fonts.verticalOffset(e.fontFamily, e.fontSize, lineHeightPx)
        val x = when (e.textAlign) { "center" -> e.width / 2; "right" -> e.width; else -> 0.0 }
        val anchor = when (e.textAlign) { "center" -> "middle"; "right" -> "end"; else -> "start" }
        val fallback = if (e.fontFamily == dev.martinvergara.pizarra.scene.FontFamily.CASCADIA) "monospace" else "sans-serif"
        e.text.split('\n').forEachIndexed { i, line ->
            sb.append("""<text x="${f(x)}" y="${f(i * lineHeightPx + offset)}" font-family="${fontName(e.fontFamily)}, $fallback" font-size="${f(e.fontSize)}px" fill="${renderer.cssColor(renderer.color(e.strokeColor))}" text-anchor="$anchor" style="white-space: pre;" direction="ltr" dominant-baseline="alphabetic">${esc(line)}</text>""")
        }
    }

    private fun svgShape(sb: StringBuilder, e: Element, renderer: SceneRenderer) {
        val shape = ShapeBuilder.build(e)
        for (d in shape.drawables) {
            val o = d.options
            for (set in d.sets) {
                val path = opsToSvg(set.ops)
                when (set.type) {
                    OpSetType.Path -> if (o.stroke != "none") {
                        val dash = o.strokeLineDash?.joinToString(" ") { SceneRenderer.f(it) }?.let { """ stroke-dasharray="$it"""" } ?: ""
                        sb.append("""<path d="$path" stroke="${renderer.cssColor(renderer.color(o.stroke))}" stroke-width="${SceneRenderer.f(o.strokeWidth)}" fill="none" stroke-linecap="round" stroke-linejoin="round"$dash/>""")
                    }
                    OpSetType.FillPath -> sb.append("""<path d="$path" stroke="none" fill="${renderer.cssColor(renderer.color(o.fill))}" fill-rule="evenodd"/>""")
                    OpSetType.FillSketch -> {
                        val fw = if (o.fillWeight < 0) o.strokeWidth / 2 else o.fillWeight
                        sb.append("""<path d="$path" stroke="${renderer.cssColor(renderer.color(o.fill))}" stroke-width="${SceneRenderer.f(fw)}" fill="none"/>""")
                    }
                }
            }
        }
        shape.freedrawOutline?.let { outline ->
            if (outline.isNotEmpty()) sb.append("""<path d="${SceneRenderer.freedrawSvg(outline)}" fill="${renderer.cssColor(renderer.color(e.strokeColor))}"/>""")
        }
    }

    private fun opsToSvg(ops: List<Op>): String {
        val f = SceneRenderer.Companion::f
        val sb = StringBuilder()
        for (op in ops) {
            val d = op.data
            when (op.op) {
                OpType.Move -> sb.append("M").append(f(d[0])).append(' ').append(f(d[1])).append(' ')
                OpType.BCurveTo -> sb.append("C").append(f(d[0])).append(' ').append(f(d[1])).append(", ")
                    .append(f(d[2])).append(' ').append(f(d[3])).append(", ").append(f(d[4])).append(' ').append(f(d[5])).append(' ')
                OpType.LineTo -> sb.append("L").append(f(d[0])).append(' ').append(f(d[1])).append(' ')
            }
        }
        return sb.toString().trim()
    }
}

fun SceneRenderer.cssColor(argb: Int): String = Colors.toCss(argb)
