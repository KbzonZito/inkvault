package dev.martinvergara.pizarra.editor

import dev.martinvergara.pizarra.scene.Element
import dev.martinvergara.pizarra.scene.ElementType
import dev.martinvergara.pizarra.scene.FontFamily
import dev.martinvergara.pizarra.scene.Roundness
import dev.martinvergara.pizarra.scene.RoundnessType

enum class Tool { Select, Pen, Shapes, Arrow, Text, Eraser }

enum class PenKind {
    /** Thick and thin with pressure. */
    Pen,
    /** The same width all along, whatever the pressure. */
    Pencil,
    Highlighter,
}

/** How the selection tool picks elements with the pen. */
enum class SelectMode {
    /** Lasso around elements; only those fully inside are picked. */
    Enclose,
    /** Lasso; anything it crosses or encloses is picked. */
    Touch,
    /** Everything the pen passes over is picked, like painting the selection. */
    Brush,
}

enum class ShapeKind(val type: String) { Rectangle(ElementType.RECTANGLE), Ellipse(ElementType.ELLIPSE), Diamond(ElementType.DIAMOND) }

enum class LinearKind(val type: String) { Arrow(ElementType.ARROW), Line(ElementType.LINE) }

/** Look of new elements; the properties panel edits it, or the selection when there is one. */
@kotlinx.serialization.Serializable
data class Style(
    val strokeColor: String = "#1e1e1e",
    val backgroundColor: String = "transparent",
    val fillStyle: String = "hachure",
    val strokeWidth: Double = 2.0,
    val strokeStyle: String = "solid",
    val roughness: Double = 1.0,
    val opacity: Double = 100.0,
    val rounded: Boolean = true,
    val fontFamily: Int = FontFamily.EXCALIFONT,
    val fontSize: Double = 20.0,
    val textAlign: String = "left",
    val startArrowhead: String? = null,
    val endArrowhead: String? = "arrow",
    /** New arrows go only horizontally and vertically (Excalidraw's elbow arrows). */
    val elbow: Boolean = false,
) {
    fun applyTo(e: Element): Element {
        var out = e.copy(
            strokeColor = strokeColor,
            opacity = opacity,
        )
        if (e.type in ElementType.shapes || e.isLinear || e.isFreedraw) {
            out = out.copy(strokeWidth = strokeWidth)
        }
        if (e.type in ElementType.shapes || e.isLinear) {
            out = out.copy(
                backgroundColor = backgroundColor, fillStyle = fillStyle, strokeStyle = strokeStyle, roughness = roughness,
                roundness = roundnessFor(e.type),
            )
        }
        if (e.isFreedraw) out = out.copy(backgroundColor = backgroundColor)
        if (e.type == ElementType.ARROW) {
            out = out.copy(startArrowhead = startArrowhead, endArrowhead = endArrowhead, elbowed = elbow)
            if (elbow) out = out.copy(roundness = null)
        }
        if (e.isText) out = out.copy(fontFamily = fontFamily, fontSize = fontSize, textAlign = if (e.containerId != null) e.textAlign else textAlign)
        return out
    }

    fun roundnessFor(type: String): Roundness? = when {
        !rounded -> null
        type == ElementType.RECTANGLE -> Roundness(RoundnessType.ADAPTIVE)
        type == ElementType.DIAMOND || type == ElementType.LINE || type == ElementType.ARROW -> Roundness(RoundnessType.PROPORTIONAL)
        else -> null
    }

    companion object {
        val pen = Style(strokeWidth = 1.0)
        val pencil = Style(strokeColor = "#1971c2", strokeWidth = 1.0)
        val highlighter = Style(strokeColor = "#fab005", strokeWidth = 4.0, opacity = 40.0)

        /** Reads the style of an element, to show it in the properties panel. */
        fun of(e: Element, base: Style) = base.copy(
            strokeColor = e.strokeColor,
            backgroundColor = e.backgroundColor,
            fillStyle = e.fillStyle,
            strokeWidth = e.strokeWidth,
            strokeStyle = e.strokeStyle,
            roughness = e.roughness,
            opacity = e.opacity,
            rounded = e.roundness != null,
            fontFamily = if (e.isText) e.fontFamily else base.fontFamily,
            fontSize = if (e.isText) e.fontSize else base.fontSize,
            textAlign = if (e.isText) e.textAlign else base.textAlign,
            startArrowhead = if (e.type == ElementType.ARROW) e.startArrowhead else base.startArrowhead,
            endArrowhead = if (e.type == ElementType.ARROW) e.endArrowhead else base.endArrowhead,
            elbow = if (e.type == ElementType.ARROW) e.elbowed else base.elbow,
        )

        /** Excalidraw's palette: the stroke and background picks of its toolbar. */
        val strokeColors = listOf("#1e1e1e", "#e03131", "#2f9e44", "#1971c2", "#f08c00", "#9c36b5", "#0c8599", "#846358")
        val backgroundColors = listOf("transparent", "#ffc9c9", "#b2f2bb", "#a5d8ff", "#ffec99", "#eebefa", "#99e9f2", "#e9ecef")
        val highlighterColors = listOf("#fab005", "#ffec99", "#b2f2bb", "#a5d8ff", "#ffc9c9", "#eebefa")
    }
}
