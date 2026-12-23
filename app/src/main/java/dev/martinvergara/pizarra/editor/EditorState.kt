package dev.martinvergara.pizarra.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.martinvergara.pizarra.scene.BoundElement
import dev.martinvergara.pizarra.scene.Binding
import dev.martinvergara.pizarra.scene.Bounds
import dev.martinvergara.pizarra.scene.Element
import dev.martinvergara.pizarra.scene.ElementType
import dev.martinvergara.pizarra.scene.Scene
import dev.martinvergara.pizarra.scene.Vec
import dev.martinvergara.pizarra.scene.arrOrNull
import dev.martinvergara.pizarra.scene.dist
import dev.martinvergara.pizarra.scene.objOrNull
import dev.martinvergara.pizarra.scene.str
import dev.martinvergara.pizarra.scene.outlineIntersection
import dev.martinvergara.pizarra.scene.rotate
import dev.martinvergara.pizarra.scene.rotatedBounds
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Measures and wraps text with the real fonts; implemented on Android with Paint. */
interface TextMetrics {
    fun width(line: String, fontFamily: Int, fontSize: Double): Double

    fun measure(text: String, fontFamily: Int, fontSize: Double, lineHeight: Double): Pair<Double, Double> {
        val lines = text.split('\n')
        val w = lines.maxOf { width(it, fontFamily, fontSize) }
        return w to lines.size * fontSize * lineHeight
    }

    /** Word wrap like Excalidraw's `wrapText`: breaks at spaces, then inside long words. */
    fun wrap(text: String, fontFamily: Int, fontSize: Double, maxWidth: Double): String {
        if (maxWidth <= 0) return text
        val out = ArrayList<String>()
        for (paragraph in text.split('\n')) {
            if (width(paragraph, fontFamily, fontSize) <= maxWidth) { out.add(paragraph); continue }
            var line = ""
            for (word in paragraph.split(' ')) {
                val candidate = if (line.isEmpty()) word else "$line $word"
                if (width(candidate, fontFamily, fontSize) <= maxWidth) { line = candidate; continue }
                if (line.isNotEmpty()) out.add(line)
                line = ""
                var rest = word
                while (width(rest, fontFamily, fontSize) > maxWidth && rest.length > 1) {
                    var n = rest.length - 1
                    while (n > 1 && width(rest.substring(0, n), fontFamily, fontSize) > maxWidth) n--
                    out.add(rest.substring(0, n))
                    rest = rest.substring(n)
                }
                line = rest
            }
            out.add(line)
        }
        return out.joinToString("\n")
    }
}

/**
 * Everything the editor knows about the open drawing: the scene, selection, current tool and
 * style, undo history and camera. Compose observes the state fields; the canvas view is told to
 * redraw through [onSceneChanged].
 */
class EditorState(initial: Scene, val metrics: TextMetrics) {
    var scene by mutableStateOf(initial)
        private set
    var selection by mutableStateOf<Set<String>>(emptySet())
    var tool by mutableStateOf(Tool.Pen)
    var penKind by mutableStateOf(PenKind.Pen)
    var shapeKind by mutableStateOf(ShapeKind.Rectangle)
    var linearKind by mutableStateOf(LinearKind.Arrow)
    var penStyle by mutableStateOf(Style.pen)
    var pencilStyle by mutableStateOf(Style.pencil)
    var highlighterStyle by mutableStateOf(Style.highlighter)
    /** Which of the saved pens is in the hand (see PenPreset). */
    var penIndex by mutableIntStateOf(0)
    /** Shapes and arrows share a place in the tool bar: the last one used. */
    var shapeTool by mutableStateOf(Tool.Shapes)
    var style by mutableStateOf(Style())
    /** Partial erases only the touched part of pen strokes; Stroke erases whole elements. */
    var eraserPartial by mutableStateOf(true)
    var selectMode by mutableStateOf(SelectMode.Enclose)
    /** The eraser draws a loop and erases what it surrounds. */
    var eraserLasso by mutableStateOf(false)
    var snapToGrid = false
    /** The pen draws straight lines. Lasts while the drawing is open, so nobody finds it on by surprise. */
    var ruler by mutableStateOf(false)

    /** Opened from a newer format than Inkvault knows: look only, until the user chooses to edit. */
    var readOnly by mutableStateOf(false)

    /** Bumped whenever the drawing changes and needs saving. */
    var revision by mutableIntStateOf(0)
        private set

    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    /** Text element being edited in the text field, if any. */
    var editingText by mutableStateOf<Element?>(null)

    var onSceneChanged: () -> Unit = {}

    // ---- camera: screen = (scene + scroll) * scale ----
    var scrollX = 0.0
    var scrollY = 0.0
    var scale = 1.0
    var density = 1.0

    /** Bumped when the camera stops moving, for UI that shows zoom. */
    var cameraRevision by mutableIntStateOf(0)
        private set

    val zoom get() = scale / density

    fun toScene(x: Float, y: Float) = Vec(x / scale - scrollX, y / scale - scrollY)
    fun toScreenX(x: Double) = ((x + scrollX) * scale).toFloat()
    fun toScreenY(y: Double) = ((y + scrollY) * scale).toFloat()

    fun pan(dx: Float, dy: Float) {
        scrollX += dx / scale
        scrollY += dy / scale
    }

    fun zoomAround(factor: Double, fx: Float, fy: Float) {
        val before = toScene(fx, fy)
        scale = (scale * factor).coerceIn(0.1 * density, 10.0 * density)
        // Keep the point under the fingers in place
        scrollX = fx / scale - before.x
        scrollY = fy / scale - before.y
    }

    fun cameraSettled() { cameraRevision++ }

    /** Frames the drawing in the part of the screen the controls leave free ([bottom] is theirs). */
    fun fitToContent(width: Int, fullHeight: Int, padding: Float, bottom: Float = 0f) {
        val height = (fullHeight - bottom).coerceAtLeast(fullHeight / 2f)
        val b = scene.bounds()
        if (b == null || b.width <= 0 && b.height <= 0) {
            scale = density
            scrollX = width / 2.0 / scale
            scrollY = height / 3.0 / scale
        } else {
            val sx = (width - 2 * padding) / max(b.width, 1.0)
            val sy = (height - 2 * padding) / max(b.height, 1.0)
            scale = min(min(sx, sy), 1.5 * density).coerceAtLeast(0.1 * density)
            scrollX = width / 2.0 / scale - b.center.x
            scrollY = height / 2.0 / scale - b.center.y
        }
        cameraSettled()
    }

    // ---- history ----
    private val undoStack = ArrayDeque<Pair<List<Element>, Set<String>>>()
    private val redoStack = ArrayDeque<Pair<List<Element>, Set<String>>>()
    private var pending: Pair<List<Element>, Set<String>>? = null

    /** Starts a change that may span many frames (a drag); [end] records it once. */
    fun begin() {
        if (pending == null) pending = scene.elements to selection
    }

    fun end() {
        val before = pending ?: return
        pending = null
        if (before.first !== scene.elements) push(before)
    }

    private fun push(before: Pair<List<Element>, Set<String>>) {
        undoStack.addLast(before)
        while (undoStack.size > 200) undoStack.removeFirst()
        redoStack.clear()
        canUndo = true
        canRedo = false
    }

    /** Replaces the elements live (during a gesture); history is handled by [begin]/[end]. */
    fun setElements(elements: List<Element>) = setElementsRaw(placeLabels(elements))

    /** Keeps arrow labels at the middle of their arrows, wherever the arrows went. */
    fun placeLabels(elements: List<Element>): List<Element> {
        if (elements.none { it.isText && it.containerId != null }) return elements
        val byId = elements.associateBy { it.id }
        return elements.map { t ->
            if (!t.isText || t.isDeleted) return@map t
            val c = t.containerId?.let { byId[it] }?.takeIf { it.isLinear } ?: return@map t
            val m = labelAnchor(c)
            val nx = m.x - t.width / 2
            val ny = m.y - t.height / 2
            if (kotlin.math.abs(nx - t.x) < 1e-6 && kotlin.math.abs(ny - t.y) < 1e-6) t else t.copy(x = nx, y = ny, angle = 0.0)
        }
    }

    private fun setElementsRaw(elements: List<Element>) {
        scene = scene.copy(elements = elements)
        revision++
        onSceneChanged()
    }

    /** A complete, undoable change. */
    fun commit(elements: List<Element>, newSelection: Set<String> = selection) {
        if (pending == null) push(scene.elements to selection)
        selection = newSelection
        setElements(elements)
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(scene.elements to selection)
        selection = prev.second.filter { id -> prev.first.any { it.id == id && !it.isDeleted } }.toSet()
        setElements(prev.first)
        canUndo = undoStack.isNotEmpty()
        canRedo = true
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(scene.elements to selection)
        selection = next.second.filter { id -> next.first.any { it.id == id && !it.isDeleted } }.toSet()
        setElements(next.first)
        canUndo = true
        canRedo = redoStack.isNotEmpty()
    }

    /** Undo and redo steps, to keep them when a drawing is closed and opened again in the same session. */
    class History(
        val undo: List<Pair<List<Element>, Set<String>>>,
        val redo: List<Pair<List<Element>, Set<String>>>,
        val scene: List<Element>,
    )

    fun history() = History(undoStack.toList(), redoStack.toList(), scene.elements)

    /** Restores [h] if it was taken from exactly this drawing as it is now. */
    fun restoreHistory(h: History): Boolean {
        if (h.scene.size != scene.elements.size || h.scene.zip(scene.elements).any { (a, b) -> a.id != b.id || a.version != b.version || a.isDeleted != b.isDeleted }) return false
        undoStack.clear(); undoStack.addAll(h.undo)
        redoStack.clear(); redoStack.addAll(h.redo)
        canUndo = undoStack.isNotEmpty(); canRedo = redoStack.isNotEmpty()
        return true
    }

    /** Replaces the elements as one undoable step (restoring a version, recovering unsaved work). */
    fun replaceUndoably(elements: List<Element>) {
        commit(elements, emptySet())
    }

    // ---- groups, locks, flips and links ----

    /** Units of the selection: whole groups count as one. */
    val selectionIsGroup: Boolean
        get() {
            val sel = selectedElements.filter { it.containerId == null }
            val g = sel.firstOrNull()?.groupIds?.lastOrNull() ?: return false
            return sel.size > 1 && sel.all { it.groupIds.lastOrNull() == g }
        }

    fun group() {
        val ids = expandWithBound(selection)
        if (ids.size < 2) return
        val gid = Element.newId()
        commit(scene.elements.map { if (it.id in ids) it.copy(groupIds = it.groupIds + gid).bumped() else it })
    }

    fun ungroup() {
        val ids = expandWithBound(selection)
        val groups = scene.elements.filter { it.id in ids }.mapNotNull { it.groupIds.lastOrNull() }.toSet()
        if (groups.isEmpty()) return
        commit(scene.elements.map { e ->
            val last = e.groupIds.lastOrNull()
            if (e.id in ids && last != null && last in groups) e.copy(groupIds = e.groupIds.dropLast(1)).bumped() else e
        })
    }

    val selectionLocked: Boolean get() = selectedElements.isNotEmpty() && selectedElements.all { it.locked }

    fun toggleLock() {
        val lock = !selectionLocked
        val ids = expandWithBound(selection)
        commit(scene.elements.map { if (it.id in ids) it.copy(locked = lock).bumped() else it })
    }

    val hasLocked: Boolean get() = scene.elements.any { it.locked && !it.isDeleted }

    fun unlockAll() {
        val locked = scene.elements.filter { it.locked && !it.isDeleted }.map { it.id }.toSet()
        if (locked.isEmpty()) return
        commit(scene.elements.map { if (it.id in locked) it.copy(locked = false).bumped() else it }, locked)
    }

    /** Mirrors the selection across its middle, horizontally or vertically. Text stays readable. */
    fun flip(horizontal: Boolean) {
        val ids = expandWithBound(selection)
        val sel = scene.elements.filter { it.id in ids && !it.isDeleted && !it.locked }
        if (sel.isEmpty()) return
        val b = sel.map { rotatedBounds(it) }.reduce { a, c -> a.union(c) }
        val c = b.center
        fun mx(x: Double) = if (horizontal) 2 * c.x - x else x
        fun my(y: Double) = if (horizontal) y else 2 * c.y - y
        val flipped = sel.associate { e ->
            val center = e.center()
            val nc = Vec(mx(center.x), my(center.y))
            val out = if (e.isLinear || e.type == ElementType.FREEDRAW) {
                val abs = e.points.map { rotate(Vec(e.x + it.x, e.y + it.y), center, e.angle) }.map { Vec(mx(it.x), my(it.y)) }
                withAbsolutePoints(e.copy(angle = 0.0, startBinding = null, endBinding = null), abs)
            } else {
                var moved = e.copy(x = nc.x - e.width / 2, y = nc.y - e.height / 2, angle = if (e.angle == 0.0) 0.0 else (2 * Math.PI - e.angle) % (2 * Math.PI))
                if (e.type == ElementType.IMAGE) {
                    val scale = (e.raw["scale"] as? kotlinx.serialization.json.JsonArray)?.map { (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull() ?: 1.0 } ?: listOf(1.0, 1.0)
                    val ns = if (horizontal) listOf(-scale[0], scale.getOrElse(1) { 1.0 }) else listOf(scale[0], -scale.getOrElse(1) { 1.0 })
                    moved = moved.copy(raw = kotlinx.serialization.json.JsonObject(e.raw + ("scale" to kotlinx.serialization.json.JsonArray(ns.map { kotlinx.serialization.json.JsonPrimitive(it) }))))
                }
                moved
            }
            e.id to out.bumped()
        }
        // Arrows that point at flipped shapes follow them; flipped arrows keep only bindings to flipped shapes
        var elements = scene.elements.map { flipped[it.id] ?: it }
        elements = updateBoundArrows(elements, flipped.keys)
        commit(relayoutTexts(elements, flipped.keys))
    }

    val selectionLink: String? get() = selectedElements.singleOrNull { it.containerId == null }?.link
        ?: selectedElements.filter { it.containerId == null }.map { it.link }.distinct().singleOrNull()

    fun setLink(link: String?) {
        val value = link?.trim()?.takeIf { it.isNotEmpty() }
        val ids = selectedElements.filter { it.containerId == null }.map { it.id }.toSet()
        if (ids.isEmpty()) return
        commit(scene.elements.map { if (it.id in ids) it.copy(link = value).bumped() else it })
    }

    /** Replaces the whole scene (reload from disk); clears history. */
    fun replaceScene(newScene: Scene) {
        undoStack.clear(); redoStack.clear(); pending = null
        canUndo = false; canRedo = false
        selection = emptySet()
        scene = newScene
        onSceneChanged()
    }

    // ---- queries ----
    val selectedElements: List<Element> get() = scene.elements.filter { it.id in selection && !it.isDeleted }

    fun selectionBounds(): Bounds? = selectedElements.map { rotatedBounds(it) }.reduceOrNull { a, b -> a.union(b) }

    /** Look of what the pen draws now. */
    var currentPenStyle: Style
        get() = when (penKind) { PenKind.Pen -> penStyle; PenKind.Pencil -> pencilStyle; PenKind.Highlighter -> highlighterStyle }
        set(value) = when (penKind) { PenKind.Pen -> penStyle = value; PenKind.Pencil -> pencilStyle = value; PenKind.Highlighter -> highlighterStyle = value }

    /** Same color with another kind of pen; the width follows when it would make no sense there. */
    fun changePenKind(kind: PenKind) {
        if (kind == penKind) return
        val from = currentPenStyle
        val wide = kind == PenKind.Highlighter
        val width = if (wide != (penKind == PenKind.Highlighter)) (if (wide) Style.highlighter else Style.pen).strokeWidth else from.strokeWidth
        penKind = kind
        currentPenStyle = currentPenStyle.copy(strokeColor = from.strokeColor, strokeWidth = width)
    }

    /** Style the properties panel shows: the selection's, or the current tool's. */
    val activeStyle: Style
        get() {
            val first = selectedElements.firstOrNull()
            return when {
                first != null -> Style.of(first, style)
                tool == Tool.Pen -> currentPenStyle
                else -> style
            }
        }

    fun updateStyle(transform: (Style) -> Style) {
        val sel = selectedElements
        if (sel.isEmpty()) {
            when {
                tool == Tool.Pen -> currentPenStyle = transform(currentPenStyle)
                else -> style = transform(style)
            }
            return
        }
        val next = transform(Style.of(sel.first(), style))
        // Remember it for the next elements too, like Excalidraw does
        style = next.copy(fontFamily = next.fontFamily)
        val ids = selection + sel.flatMap { e -> e.boundElements.orEmpty().filter { it.type == "text" }.map { it.id } }
        var elements = scene.elements.map { e -> if (e.id in ids && !e.isDeleted) next.applyTo(e).bumped() else e }
        elements = rerouteElbows(elements, ids)
        elements = relayoutTexts(elements, ids)
        commit(elements)
    }

    // ---- editing ----
    fun add(element: Element, select: Boolean = false) {
        commit(scene.elements + element, if (select) setOf(element.id) else selection)
    }

    fun deleteSelection() {
        if (selection.isEmpty()) return
        val ids = expandWithBound(selection)
        commit(markDeleted(scene.elements, ids), emptySet())
    }

    fun delete(ids: Set<String>) {
        if (ids.isEmpty()) return
        commit(markDeleted(scene.elements, expandWithBound(ids)), selection - ids)
    }

    /** Bound text goes with its container; arrows lose their binding to deleted shapes. */
    private fun expandWithBound(ids: Set<String>): Set<String> {
        val out = ids.toMutableSet()
        for (e in scene.elements) {
            if (e.id in ids) e.boundElements.orEmpty().filter { it.type == "text" }.forEach { out.add(it.id) }
            if (e.containerId != null && e.containerId in ids) out.add(e.id)
        }
        return out
    }

    private fun markDeleted(elements: List<Element>, ids: Set<String>): List<Element> = elements.map { e ->
        when {
            e.id in ids -> e.copy(isDeleted = true).bumped()
            e.isLinear && (e.startBinding?.elementId in ids || e.endBinding?.elementId in ids) -> e.copy(
                startBinding = e.startBinding?.takeUnless { it.elementId in ids },
                endBinding = e.endBinding?.takeUnless { it.elementId in ids },
            ).bumped()
            e.boundElements?.any { it.id in ids } == true -> e.copy(boundElements = e.boundElements.filter { it.id !in ids }.ifEmpty { null }).bumped()
            else -> e
        }
    }

    fun duplicateSelection() {
        if (selection.isEmpty()) return
        val ids = expandWithBound(selection)
        val copies = cloneWithNewIds(scene.elements.filter { it.id in ids && !it.isDeleted }, 20.0, 20.0)
        commit(scene.elements + copies, copies.filter { it.containerId == null }.map { it.id }.toSet())
    }

    /** Copies with fresh ids, links between them kept and links outside them dropped. */
    private fun cloneWithNewIds(source: List<Element>, dx: Double, dy: Double): List<Element> {
        val idMap = source.associate { it.id to Element.newId() }
        val groupMap = source.flatMap { it.groupIds }.distinct().associateWith { Element.newId() }
        return source.map { e ->
            e.copy(
                id = idMap.getValue(e.id),
                x = e.x + dx, y = e.y + dy,
                seed = Element.newSeed(), version = 1, versionNonce = Element.newSeed(), updated = System.currentTimeMillis(),
                groupIds = e.groupIds.map { groupMap.getValue(it) },
                containerId = e.containerId?.let { idMap[it] },
                boundElements = e.boundElements?.mapNotNull { b -> idMap[b.id]?.let { BoundElement(it, b.type) } }?.ifEmpty { null },
                startBinding = e.startBinding?.let { b -> idMap[b.elementId]?.let { b.copy(elementId = it) } },
                endBinding = e.endBinding?.let { b -> idMap[b.elementId]?.let { b.copy(elementId = it) } },
                markdownText = null,
                raw = kotlinx.serialization.json.JsonObject(e.raw - "index"),
            )
        }
    }

    // ---- clipboard, in the format Excalidraw itself uses, so it pastes into Obsidian too ----

    fun selectionAsClipboard(): String? {
        if (selection.isEmpty()) return null
        val ids = expandWithBound(selection)
        val elements = scene.elements.filter { it.id in ids && !it.isDeleted }
        val fileIds = elements.mapNotNull { it.fileId }.toSet()
        val files = kotlinx.serialization.json.JsonObject(scene.files.filterKeys { it in fileIds })
        val json = kotlinx.serialization.json.buildJsonObject {
            put("type", kotlinx.serialization.json.JsonPrimitive("excalidraw/clipboard"))
            put("elements", kotlinx.serialization.json.JsonArray(elements.map { it.toJson() }))
            put("files", files)
        }
        return json.toString()
    }

    /** Pastes Excalidraw elements, or plain text as a text element, centered at [at]. */
    fun paste(text: String, at: Vec, textStyle: Style = style): Boolean {
        val parsed = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(text) as? kotlinx.serialization.json.JsonObject }.getOrNull()
        val type = parsed?.str("type")
        if (parsed != null && (type == "excalidraw/clipboard" || type == "excalidraw")) {
            val source = parsed["elements"]?.arrOrNull()?.mapNotNull { it.objOrNull()?.let { o -> runCatching { Element.fromJson(o) }.getOrNull() } }
                ?.filter { !it.isDeleted }.orEmpty()
            if (source.isEmpty()) return false
            val b = source.map { rotatedBounds(it) }.reduce { a, c -> a.union(c) }
            val copies = cloneWithNewIds(source, at.x - b.center.x, at.y - b.center.y)
            val files = parsed["files"]?.objOrNull()
            if (files != null && files.isNotEmpty()) scene = scene.copy(files = kotlinx.serialization.json.JsonObject(scene.files + files))
            commit(scene.elements + copies, copies.filter { it.containerId == null }.map { it.id }.toSet())
            return true
        }
        val plain = text.trim()
        if (plain.isEmpty()) return false
        val (w, h) = metrics.measure(plain, textStyle.fontFamily, textStyle.fontSize, 1.25)
        val e = textStyle.applyTo(
            Element(id = Element.newId(), type = ElementType.TEXT, x = at.x - w / 2, y = at.y - h / 2, width = w, height = h,
                text = plain, originalText = plain, lineHeight = 1.25),
        )
        commit(scene.elements + e, setOf(e.id))
        return true
    }

    // ---- partial eraser ----

    /**
     * Cuts the parts of a pen stroke within [radius] of the eraser path. Returns null when the
     * stroke is not touched, or the pieces that remain (maybe none).
     */
    fun eraseFromFreedraw(e: Element, path: List<Vec>, radius: Double): List<Element>? {
        val pts = e.points.map { Vec(it.x + e.x, it.y + e.y) }
        if (pts.isEmpty()) return null
        val r = radius + e.strokeWidth * 2
        val removed = BooleanArray(pts.size) { i -> distToPath(pts[i], path) < r }
        val cut = BooleanArray(maxOf(0, pts.size - 1)) { i ->
            removed[i] || removed[i + 1] || path.zipWithNext().any { (a, b) -> segmentDistance(pts[i], pts[i + 1], a, b) < r } ||
                (path.size == 1 && distToSegment(path[0], pts[i], pts[i + 1]) < r)
        }
        if (removed.none { it } && cut.none { it }) return null
        val pieces = ArrayList<Element>()
        var run = ArrayList<Int>()
        fun flush() {
            if (run.size >= 2) {
                val abs = run.map { pts[it] }
                val base = if (e.pressures.size == pts.size) run.map { e.pressures[it] } else run.map { 0.5f }
                val pressures = taperCuts(abs, base, cutStart = run.first() > 0, cutEnd = run.last() < pts.size - 1, e.strokeWidth)
                val id = if (pieces.isEmpty()) e.id else Element.newId()
                pieces.add(
                    withAbsolutePoints(e, abs).copy(
                        id = id, pressures = pressures, simulatePressure = false,
                        seed = if (pieces.isEmpty()) e.seed else Element.newSeed(), boundElements = null,
                    ).bumped(),
                )
            }
            run = ArrayList()
        }
        for (i in pts.indices) {
            if (removed[i]) { flush(); continue }
            if (run.isNotEmpty() && cut[i - 1]) flush()
            run.add(i)
        }
        flush()
        return pieces
    }

    /**
     * Thins a piece towards the ends the eraser cut, so they come to a point like a real stroke
     * instead of ending blunt. Pressures are kept explicit, which Obsidian draws the same way.
     */
    private fun taperCuts(pts: List<Vec>, pressures: List<Float>, cutStart: Boolean, cutEnd: Boolean, strokeWidth: Double): List<Float> {
        if (!cutStart && !cutEnd) return pressures
        val ramp = strokeWidth * 8 + 4
        val fromStart = DoubleArray(pts.size)
        for (i in 1 until pts.size) fromStart[i] = fromStart[i - 1] + dist(pts[i - 1], pts[i])
        val total = fromStart.last()
        return pressures.mapIndexed { i, p ->
            var k = 1.0
            if (cutStart) k = minOf(k, 0.2 + 0.8 * (fromStart[i] / ramp).coerceAtMost(1.0))
            if (cutEnd) k = minOf(k, 0.2 + 0.8 * ((total - fromStart[i]) / ramp).coerceAtMost(1.0))
            (p * k).toFloat().coerceIn(0.05f, 1f)
        }
    }

    private fun distToPath(p: Vec, path: List<Vec>): Double =
        if (path.size == 1) dist(p, path[0]) else path.zipWithNext().minOf { (a, b) -> distToSegment(p, a, b) }

    private fun segmentDistance(a: Vec, b: Vec, c: Vec, d: Vec): Double =
        minOf(minOf(distToSegment(a, c, d), distToSegment(b, c, d)), minOf(distToSegment(c, a, b), distToSegment(d, a, b)))
            .let { if (segmentsCross(a, b, c, d)) 0.0 else it }

    private fun segmentsCross(a: Vec, b: Vec, c: Vec, d: Vec): Boolean {
        fun cross(o: Vec, p: Vec, q: Vec) = (p.x - o.x) * (q.y - o.y) - (p.y - o.y) * (q.x - o.x)
        val d1 = cross(c, d, a); val d2 = cross(c, d, b); val d3 = cross(a, b, c); val d4 = cross(a, b, d)
        return (d1 > 0) != (d2 > 0) && (d3 > 0) != (d4 > 0)
    }

    private fun distToSegment(p: Vec, a: Vec, b: Vec): Double {
        val dx = b.x - a.x; val dy = b.y - a.y
        val len = dx * dx + dy * dy
        val t = if (len == 0.0) 0.0 else (((p.x - a.x) * dx + (p.y - a.y) * dy) / len).coerceIn(0.0, 1.0)
        return kotlin.math.hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
    }

    fun bringToFront() = reorder { sel, rest -> rest + sel }
    fun sendToBack() = reorder { sel, rest -> sel + rest }

    private fun reorder(arrange: (List<Element>, List<Element>) -> List<Element>) {
        if (selection.isEmpty()) return
        val ids = expandWithBound(selection)
        val (sel, rest) = scene.elements.partition { it.id in ids }
        // Fractional indices no longer ascend; dropping them lets Excalidraw rebuild the order
        val strip = { e: Element -> e.copy(raw = kotlinx.serialization.json.JsonObject(e.raw - "index")).bumped() }
        commit(arrange(sel.map(strip), rest))
    }

    fun selectAll() {
        selection = scene.elements.filter { !it.isDeleted && it.containerId == null }.map { it.id }.toSet()
        onSceneChanged()
    }

    // ---- moving and transforming (live during gestures) ----

    /** Moves [ids] (plus their bound text) from their [origin] state by (dx, dy). */
    fun moveFrom(origin: List<Element>, ids: Set<String>, dx: Double, dy: Double) {
        val all = expandWithBound(ids)
        val byId = origin.associateBy { it.id }
        var elements = scene.elements.map { e ->
            val o = byId[e.id]
            if (e.id in all && o != null) e.copy(x = o.x + dx, y = o.y + dy) else e
        }
        // Arrows that move with the selection keep their bindings; the others follow the shapes
        elements = updateBoundArrows(elements, all)
        setElements(elements)
    }

    /** Scales elements from [origin] by (sx, sy) around [anchor] (scene coordinates). */
    fun scaleFrom(origin: List<Element>, ids: Set<String>, anchor: Vec, sx: Double, sy: Double) {
        val all = expandWithBound(ids)
        val byId = origin.associateBy { it.id }
        var elements = scene.elements.map { e ->
            val o = byId[e.id]
            if (e.id !in all || o == null || o.containerId != null) e else scaled(o, anchor, sx, sy)
        }
        elements = relayoutTexts(elements, all)
        elements = updateBoundArrows(elements, all)
        setElements(elements)
    }

    private fun scaled(o: Element, anchor: Vec, sx: Double, sy: Double): Element {
        val nx = anchor.x + (o.x - anchor.x) * sx
        val ny = anchor.y + (o.y - anchor.y) * sy
        return when {
            o.hasPoints -> {
                val pts = o.points.map { Vec(it.x * sx, it.y * sy) }
                val b = Bounds(pts.minOf { it.x }, pts.minOf { it.y }, pts.maxOf { it.x }, pts.maxOf { it.y })
                o.copy(x = nx, y = ny, points = pts, width = b.width, height = b.height)
            }
            o.isText -> {
                val k = max(0.1, min(kotlin.math.abs(sx), kotlin.math.abs(sy)))
                o.copy(x = nx, y = ny, fontSize = max(4.0, o.fontSize * k), width = o.width * k, height = o.height * k)
            }
            else -> {
                var w = o.width * sx
                var h = o.height * sy
                var x = nx
                var y = ny
                if (w < 0) { x += w; w = -w }
                if (h < 0) { y += h; h = -h }
                o.copy(x = x, y = y, width = max(1.0, w), height = max(1.0, h))
            }
        }
    }

    /** Rotates elements from [origin] by [delta] radians around [pivot]. */
    fun rotateFrom(origin: List<Element>, ids: Set<String>, pivot: Vec, delta: Double) {
        val all = expandWithBound(ids)
        val byId = origin.associateBy { it.id }
        var elements = scene.elements.map { e ->
            val o = byId[e.id]
            if (e.id !in all || o == null) e else {
                val c = o.center()
                val nc = rotate(c, pivot, delta)
                o.copy(x = o.x + nc.x - c.x, y = o.y + nc.y - c.y, angle = normalizeAngle(o.angle + delta))
            }
        }
        elements = updateBoundArrows(elements, all)
        setElements(elements)
    }

    private fun normalizeAngle(a: Double): Double {
        var r = a % (2 * Math.PI)
        if (r < 0) r += 2 * Math.PI
        return r
    }

    /** Finishes a transform: bumps versions of what changed. */
    fun finishTransform(origin: List<Element>) {
        val byId = origin.associateBy { it.id }
        val elements = scene.elements.map { e -> if (byId[e.id] != null && byId[e.id] !== e) e.bumped() else e }
        setElements(elements)
        end()
    }

    // ---- arrows bound to shapes ----

    fun bindableAt(p: Vec, exclude: String? = null, tolerance: Double = 12.0): Element? =
        scene.elements.asReversed().firstOrNull { e ->
            !e.isDeleted && e.id != exclude && (e.type in ElementType.shapes || e.isText && e.containerId == null || e.type == ElementType.IMAGE) &&
                rotatedBounds(e).contains(p, tolerance / zoom) && dev.martinvergara.pizarra.scene.hitTest(e, p, tolerance / zoom).let { hit ->
                    hit || dev.martinvergara.pizarra.scene.pointInPolygon(rotate(p, e.center(), -e.angle), dev.martinvergara.pizarra.scene.outline(e))
                }
        }

    /** Snaps an arrow's end onto [target]'s outline, aiming at its center from [from]. */
    fun snapToOutline(target: Element, from: Vec, gap: Double = 4.0): Vec {
        val hit = outlineIntersection(target, from) ?: return target.center()
        val d = dist(from, hit)
        if (d < 1e-6) return hit
        return Vec(hit.x + (from.x - hit.x) / d * gap, hit.y + (from.y - hit.y) / d * gap)
    }

    /** Records the binding on both sides. */
    fun bind(elements: List<Element>, arrowId: String, startId: String?, endId: String?): List<Element> {
        val byId = elements.associateBy { it.id }
        return elements.map { e -> bindOne(e, byId, arrowId, startId, endId) }
    }

    private fun bindOne(e: Element, byId: Map<String, Element>, arrowId: String, startId: String?, endId: String?): Element =
        when (e.id) {
            arrowId -> {
                val abs = e.points.map { Vec(e.x + it.x, e.y + it.y) }
                e.copy(
                    startBinding = startId?.let { Binding(it, 0.0, 4.0, if (e.elbowed) fixedPoint(byId[it], abs.first()) else kotlinx.serialization.json.JsonObject(emptyMap())) },
                    endBinding = endId?.let { Binding(it, 0.0, 4.0, if (e.elbowed) fixedPoint(byId[it], abs.last()) else kotlinx.serialization.json.JsonObject(emptyMap())) },
                )
            }
            startId, endId -> {
                val list = e.boundElements.orEmpty()
                if (list.any { it.id == arrowId }) e else e.copy(boundElements = list + BoundElement(arrowId, "arrow")).bumped()
            }
            else -> e
        }

    /** Excalidraw elbow arrows remember where on the shape they attach, as a fraction of its size. */
    private fun fixedPoint(target: Element?, at: Vec): kotlinx.serialization.json.JsonObject {
        if (target == null || target.width <= 0 || target.height <= 0) return kotlinx.serialization.json.JsonObject(emptyMap())
        val fx = ((at.x - target.x) / target.width).coerceIn(0.0, 1.0)
        val fy = ((at.y - target.y) / target.height).coerceIn(0.0, 1.0)
        return kotlinx.serialization.json.JsonObject(mapOf("fixedPoint" to kotlinx.serialization.json.JsonArray(listOf(
            kotlinx.serialization.json.JsonPrimitive(Math.round(fx * 10000) / 10000.0), kotlinx.serialization.json.JsonPrimitive(Math.round(fy * 10000) / 10000.0),
        ))))
    }

    /** Re-draws elbow arrows among [ids] as horizontal and vertical segments between their ends. */
    fun rerouteElbows(elements: List<Element>, ids: Set<String>): List<Element> {
        val byId = elements.associateBy { it.id }
        val out = elements.map { a ->
            if (!a.elbowed || a.id !in ids || a.points.size < 2 || a.isDeleted) return@map a
            val abs = a.points.map { Vec(a.x + it.x, a.y + it.y) }
            val s = a.startBinding?.elementId?.let { byId[it] }?.takeUnless { it.isDeleted }
            val t = a.endBinding?.elementId?.let { byId[it] }?.takeUnless { it.isDeleted }
            withAbsolutePoints(a, elbowRoute(abs.first(), abs.last(), s, t))
        }
        val rebound = out.filter { it.elbowed && it.id in ids && (it.startBinding != null || it.endBinding != null) }
        return rebound.fold(out) { acc, a -> bind(acc, a.id, a.startBinding?.elementId, a.endBinding?.elementId) }
    }

    /**
     * Horizontal and vertical segments from [from] to [to]. A bound end leaves its shape from the
     * middle of the side that faces the other end.
     */
    fun elbowRoute(from: Vec, to: Vec, startShape: Element?, endShape: Element?, gap: Double = 4.0): List<Vec> {
        val aim0 = endShape?.center() ?: to
        val aim1 = startShape?.center() ?: from
        fun side(shape: Element, toward: Vec): Pair<Vec, Boolean> {
            val c = shape.center()
            val dx = toward.x - c.x; val dy = toward.y - c.y
            val horizontal = kotlin.math.abs(dx) >= kotlin.math.abs(dy)
            val p = if (horizontal) Vec(if (dx >= 0) shape.x + shape.width + gap else shape.x - gap, c.y)
            else Vec(c.x, if (dy >= 0) shape.y + shape.height + gap else shape.y - gap)
            return p to horizontal
        }
        val d = Vec(aim0.x - aim1.x, aim0.y - aim1.y)
        val freeHorizontal = kotlin.math.abs(d.x) >= kotlin.math.abs(d.y)
        val (s, sh) = startShape?.let { side(it, aim0) } ?: (from to freeHorizontal)
        val (e, eh) = endShape?.let { side(it, aim1) } ?: (to to (if (startShape != null) sh else freeHorizontal))
        val pts = when {
            sh && eh -> { val mx = (s.x + e.x) / 2; listOf(s, Vec(mx, s.y), Vec(mx, e.y), e) }
            !sh && !eh -> { val my = (s.y + e.y) / 2; listOf(s, Vec(s.x, my), Vec(e.x, my), e) }
            sh -> listOf(s, Vec(e.x, s.y), e)
            else -> listOf(s, Vec(s.x, e.y), e)
        }
        // Drop repeated and in-line points, so a straight connection stays two points
        val clean = ArrayList<Vec>()
        for (p in pts) {
            if (clean.isNotEmpty() && dist(clean.last(), p) < 0.5) continue
            if (clean.size >= 2) {
                val a = clean[clean.size - 2]; val b = clean.last()
                val inLine = (kotlin.math.abs(a.x - b.x) < 0.5 && kotlin.math.abs(b.x - p.x) < 0.5) || (kotlin.math.abs(a.y - b.y) < 0.5 && kotlin.math.abs(b.y - p.y) < 0.5)
                if (inLine) clean[clean.size - 1] = p else clean.add(p)
            } else clean.add(p)
        }
        return if (clean.size >= 2) clean else listOf(s, e)
    }

    /** Re-aims arrows bound to moved shapes; arrows that moved themselves just keep going. */
    fun updateBoundArrows(elements: List<Element>, moved: Set<String>): List<Element> {
        val byId = elements.associateBy { it.id }
        return elements.map { a ->
            if (!a.isLinear || a.isDeleted || a.points.size < 2 || a.id in moved) return@map a
            val s = a.startBinding?.elementId?.takeIf { it in moved }?.let { byId[it] }?.takeUnless { it.isDeleted }
            val t = a.endBinding?.elementId?.takeIf { it in moved }?.let { byId[it] }?.takeUnless { it.isDeleted }
            if (s == null && t == null) return@map a
            if (a.elbowed) {
                val abs = a.points.map { Vec(a.x + it.x, a.y + it.y) }
                val st = a.startBinding?.elementId?.let { byId[it] }?.takeUnless { it.isDeleted }
                val et = a.endBinding?.elementId?.let { byId[it] }?.takeUnless { it.isDeleted }
                return@map withAbsolutePoints(a, elbowRoute(abs.first(), abs.last(), st, et))
            }
            val pts = a.points.map { Vec(a.x + it.x, a.y + it.y) }.toMutableList()
            val startTarget = a.startBinding?.elementId?.let { byId[it] }
            val endTarget = a.endBinding?.elementId?.let { byId[it] }
            // Aim each end from the other end (or from the other shape's center when both are bound)
            if (s != null) {
                val from = if (pts.size > 2) pts[1] else endTarget?.center() ?: pts.last()
                pts[0] = snapToOutline(s, from, a.startBinding!!.gap.coerceIn(0.0, 20.0))
            }
            if (t != null) {
                val from = if (pts.size > 2) pts[pts.size - 2] else startTarget?.center() ?: pts.first()
                pts[pts.size - 1] = snapToOutline(t, from, a.endBinding!!.gap.coerceIn(0.0, 20.0))
            }
            withAbsolutePoints(a, pts)
        }
    }

    // ---- text ----

    fun maxTextWidth(container: Element): Double = when {
        container.isLinear -> max(80.0, dev.martinvergara.pizarra.scene.pathLength(container.points) * 0.7)
        else -> shapeTextWidth(container)
    }

    private fun shapeTextWidth(container: Element): Double = when (container.type) {
        ElementType.ELLIPSE -> (container.width / 2 * sqrt(2.0)).roundToInt() - BOUND_TEXT_PADDING * 2
        ElementType.DIAMOND -> (container.width / 2).roundToInt() - BOUND_TEXT_PADDING * 2
        else -> container.width - BOUND_TEXT_PADDING * 2
    }

    /** Re-wraps and re-centers bound text, and resizes free text, after edits. */
    fun relayoutTexts(elements: List<Element>, changed: Set<String>): List<Element> {
        val byId = elements.associateBy { it.id }
        val grow = HashMap<String, Double>()
        val out = elements.map { t ->
            if (!t.isText || t.isDeleted) return@map t
            val container = t.containerId?.let { byId[it] }
            if (container == null) {
                if (t.id !in changed || !t.autoResize) return@map t
                val (w, h) = metrics.measure(t.text, t.fontFamily, t.fontSize, t.lineHeight)
                return@map t.copy(width = w, height = h)
            }
            if (t.id !in changed && container.id !in changed) return@map t
            val wrapped = metrics.wrap(t.originalText, t.fontFamily, t.fontSize, maxTextWidth(container))
            val (w, h) = metrics.measure(wrapped, t.fontFamily, t.fontSize, t.lineHeight)
            val needed = h + BOUND_TEXT_PADDING * 2 * (if (container.type == ElementType.RECTANGLE) 1.0 else 1.6)
            if (needed > container.height && !container.isLinear) grow[container.id] = needed
            t.copy(text = wrapped, width = w, height = h)
        }
        val grown = out.map { e -> grow[e.id]?.let { h -> e.copy(height = h) } ?: e }
        val grownById = grown.associateBy { it.id }
        return grown.map { t ->
            val c = t.containerId?.let { grownById[it] } ?: return@map t
            if (!t.isText || (t.id !in changed && c.id !in changed && c.id !in grow)) return@map t
            if (c.isLinear) {
                val m = labelAnchor(c)
                return@map t.copy(x = m.x - t.width / 2, y = m.y - t.height / 2, angle = 0.0)
            }
            t.copy(x = c.x + (c.width - t.width) / 2, y = c.y + (c.height - t.height) / 2, angle = c.angle)
        }
    }

    // ---- align and distribute ----

    enum class Align { Left, CenterH, Right, Top, Middle, Bottom, SpreadH, SpreadV }

    /** Lines up the selected elements (each group or container moves as one) along an edge or center, or spaces them evenly. */
    fun align(how: Align) {
        val units = selectedElements.filter { it.containerId == null }.groupBy { it.groupIds.lastOrNull() ?: it.id }.values.toList()
        if (units.size < 2) return
        val boxes = units.map { u -> u to u.map { rotatedBounds(it) }.reduce { a, b -> a.union(b) } }
        val all = boxes.map { it.second }.reduce { a, b -> a.union(b) }
        val moves = HashMap<String, Vec>()
        fun shift(unit: List<Element>, dx: Double, dy: Double) { for (e in unit) moves[e.id] = Vec(dx, dy) }
        when (how) {
            Align.Left -> boxes.forEach { (u, b) -> shift(u, all.minX - b.minX, 0.0) }
            Align.CenterH -> boxes.forEach { (u, b) -> shift(u, all.center.x - b.center.x, 0.0) }
            Align.Right -> boxes.forEach { (u, b) -> shift(u, all.maxX - b.maxX, 0.0) }
            Align.Top -> boxes.forEach { (u, b) -> shift(u, 0.0, all.minY - b.minY) }
            Align.Middle -> boxes.forEach { (u, b) -> shift(u, 0.0, all.center.y - b.center.y) }
            Align.Bottom -> boxes.forEach { (u, b) -> shift(u, 0.0, all.maxY - b.maxY) }
            Align.SpreadH, Align.SpreadV -> {
                if (boxes.size < 3) return
                val horizontal = how == Align.SpreadH
                val sorted = boxes.sortedBy { if (horizontal) it.second.center.x else it.second.center.y }
                val size = sorted.sumOf { if (horizontal) it.second.width else it.second.height }
                val span = if (horizontal) all.width else all.height
                val gap = (span - size) / (sorted.size - 1)
                var cursor = if (horizontal) all.minX else all.minY
                for ((u, b) in sorted) {
                    if (horizontal) shift(u, cursor - b.minX, 0.0) else shift(u, 0.0, cursor - b.minY)
                    cursor += (if (horizontal) b.width else b.height) + gap
                }
            }
        }
        val moved = expandWithBound(moves.keys)
        var elements = scene.elements.map { e ->
            val d = moves[e.id] ?: e.containerId?.let { moves[it] } ?: return@map e
            if (e.id in moved) e.copy(x = e.x + d.x, y = e.y + d.y).bumped() else e
        }
        elements = updateBoundArrows(elements, moved)
        commit(elements)
    }

    /** Applies the text field's content; empty text deletes the element. */
    fun finishTextEdit(element: Element, newText: String) {
        editingText = null
        val exists = scene.elements.any { it.id == element.id }
        if (newText.isBlank()) {
            if (exists) delete(setOf(element.id)) else onSceneChanged()
            return
        }
        val updated = element.copy(text = newText, originalText = newText, markdownText = null).let { e ->
            val (w, h) = metrics.measure(newText, e.fontFamily, e.fontSize, e.lineHeight)
            e.copy(width = w, height = h)
        }.bumped()
        var elements = if (exists) scene.elements.map { if (it.id == element.id) updated else it } else scene.elements + updated
        if (updated.containerId != null) {
            elements = elements.map { c ->
                if (c.id == updated.containerId && c.boundElements.orEmpty().none { it.id == updated.id }) {
                    c.copy(boundElements = c.boundElements.orEmpty() + BoundElement(updated.id, "text")).bumped()
                } else c
            }
        }
        elements = relayoutTexts(elements, setOf(updated.id))
        commit(elements, if (updated.containerId != null) setOf(updated.containerId) else setOf(updated.id))
    }

    companion object {
        const val BOUND_TEXT_PADDING = 5.0

        /** Where a ruled line ends: near a multiple of 45° it goes exactly there. */
        fun ruled(from: Vec, to: Vec): Vec {
            val length = dist(from, to)
            if (length == 0.0) return to
            val angle = kotlin.math.atan2(to.y - from.y, to.x - from.x)
            val step = Math.PI / 4
            val near = Math.round(angle / step) * step
            if (kotlin.math.abs(angle - near) > Math.toRadians(7.0)) return to
            return Vec(from.x + kotlin.math.cos(near) * length, from.y + kotlin.math.sin(near) * length)
        }

        /** Where an arrow's label sits: halfway along the arrow. */
        fun labelAnchor(e: Element): Vec {
            val pts = e.points.map { rotate(Vec(e.x + it.x, e.y + it.y), e.center(), e.angle) }
            if (pts.size < 2) return e.center()
            val half = dev.martinvergara.pizarra.scene.pathLength(pts) / 2
            var walked = 0.0
            for (i in 1 until pts.size) {
                val d = dist(pts[i - 1], pts[i])
                if (walked + d >= half && d > 0) {
                    val t = (half - walked) / d
                    return Vec(pts[i - 1].x + (pts[i].x - pts[i - 1].x) * t, pts[i - 1].y + (pts[i].y - pts[i - 1].y) * t)
                }
                walked += d
            }
            return pts.last()
        }

        /** Re-bases a linear element so its first point is (0, 0), as Excalidraw keeps them. */
        fun withAbsolutePoints(e: Element, absolute: List<Vec>): Element {
            val origin = absolute.first()
            val pts = absolute.map { Vec(it.x - origin.x, it.y - origin.y) }
            val b = Bounds(pts.minOf { it.x }, pts.minOf { it.y }, pts.maxOf { it.x }, pts.maxOf { it.y })
            return e.copy(x = origin.x, y = origin.y, points = pts, width = b.width, height = b.height)
        }
    }
}
