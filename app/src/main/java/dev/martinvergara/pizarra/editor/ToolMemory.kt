package dev.martinvergara.pizarra.editor

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The tools and their options as the user left them, kept across drawings and app restarts.
 * Stored as JSON so new fields can be added later without losing what was saved.
 */
@Serializable
data class ToolMemory(
    val tool: String = Tool.Pen.name,
    val penKind: String = PenKind.Pen.name,
    val shapeKind: String = ShapeKind.Rectangle.name,
    val linearKind: String = LinearKind.Arrow.name,
    val penStyle: Style = Style.pen,
    val pencilStyle: Style = Style.pencil,
    val highlighterStyle: Style = Style.highlighter,
    val penIndex: Int = 0,
    val shapeTool: String = Tool.Shapes.name,
    val style: Style = Style(),
    val eraserPartial: Boolean = true,
    val selectMode: String = SelectMode.Enclose.name,
    val eraserLasso: Boolean = false,
) {
    fun applyTo(state: EditorState) {
        state.tool = enumValues<Tool>().firstOrNull { it.name == tool } ?: Tool.Pen
        state.penKind = enumValues<PenKind>().firstOrNull { it.name == penKind } ?: PenKind.Pen
        state.shapeKind = enumValues<ShapeKind>().firstOrNull { it.name == shapeKind } ?: ShapeKind.Rectangle
        state.linearKind = enumValues<LinearKind>().firstOrNull { it.name == linearKind } ?: LinearKind.Arrow
        state.penStyle = penStyle
        state.pencilStyle = pencilStyle
        state.highlighterStyle = highlighterStyle
        state.penIndex = penIndex
        state.shapeTool = if (shapeTool == Tool.Arrow.name) Tool.Arrow else Tool.Shapes
        state.style = style
        state.eraserPartial = eraserPartial
        state.selectMode = enumValues<SelectMode>().firstOrNull { it.name == selectMode } ?: SelectMode.Enclose
        state.eraserLasso = eraserLasso
    }

    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

        fun of(state: EditorState) = ToolMemory(
            tool = state.tool.name, penKind = state.penKind.name, shapeKind = state.shapeKind.name, linearKind = state.linearKind.name,
            penStyle = state.penStyle, pencilStyle = state.pencilStyle, highlighterStyle = state.highlighterStyle, penIndex = state.penIndex, shapeTool = state.shapeTool.name, style = state.style, eraserPartial = state.eraserPartial,
            selectMode = state.selectMode.name, eraserLasso = state.eraserLasso,
        )

        fun decode(text: String?): ToolMemory? = text?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() }
    }
}
