package dev.martinvergara.pizarra.editor

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.brush.Brush
import androidx.ink.brush.StockBrushes
import androidx.ink.strokes.Stroke
import dev.martinvergara.pizarra.render.Colors
import dev.martinvergara.pizarra.render.SceneRenderer
import dev.martinvergara.pizarra.scene.Bounds
import dev.martinvergara.pizarra.scene.Element
import dev.martinvergara.pizarra.scene.ElementType
import dev.martinvergara.pizarra.scene.Vec
import dev.martinvergara.pizarra.scene.dist
import dev.martinvergara.pizarra.scene.hitTest
import dev.martinvergara.pizarra.scene.insideLasso
import dev.martinvergara.pizarra.scene.intersectsPath
import dev.martinvergara.pizarra.scene.rotate
import dev.martinvergara.pizarra.scene.rotatedBounds
import dev.martinvergara.pizarra.settings.PenButton
import dev.martinvergara.pizarra.settings.StylusMode
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The drawing surface. The pen's live stroke goes through androidx.ink's front-buffered
 * [InProgressStrokesView] for low latency; finished strokes become Excalidraw freedraw elements
 * drawn by [SceneRenderer] underneath. Fingers move the canvas; the pen (or a finger, when no pen
 * is used) works with the current tool.
 */
@SuppressLint("ViewConstructor")
class CanvasView(context: Context, private val state: EditorState, private val renderer: SceneRenderer) : FrameLayout(context) {
    private val layer = SceneLayer(context)
    private val ink = InProgressStrokesView(context)

    // Settings pushed from Compose
    var stylusMode = StylusMode.Auto
    var penButton = PenButton.Eraser
    var showGrid = true
        set(value) { field = value; layer.invalidate() }
    var gridColor = 0x33000000
    var accentColor = 0xFF2E3192.toInt()
    var backgroundColorOverride: Int? = null
    var haptics = true
    /** Hold the pen still at the end of a stroke to turn it into a clean shape. */
    var shapeRecognition = true

    /** Development builds show how long pen samples take to reach the app. */
    private val latency = if (dev.martinvergara.pizarra.BuildConfig.DEBUG) LatencyProbe() else null

    /** Called when a gesture that draws starts and stops, to fade the UI away while drawing. */
    var onDrawingChanged: (Boolean) -> Unit = {}
    /** Text tool tapped: edit [Element] (new or existing). */
    var onEditText: (Element) -> Unit = {}
    /** A stylus was used: Auto mode stops drawing with fingers. */
    var onStylusSeen: () -> Unit = {}
    var stylusSeen = false

    private val density = resources.displayMetrics.density

    init {
        state.density = density.toDouble()
        if (state.scale == 1.0) state.scale = density.toDouble()
        addView(layer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(ink, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        ink.addFinishedStrokesListener(object : InProgressStrokesFinishedListener {
            override fun onStrokesFinished(strokes: Map<InProgressStrokeId, Stroke>) = commitStrokes(strokes)
        })
        ink.eagerInit()
        state.onSceneChanged = { layer.invalidate() }
    }

    fun redraw() = layer.invalidate()

    // ------------------------------------------------------------------ input routing

    private enum class Mode { None, Tool, Navigate, Ignore }

    private var mode = Mode.None
    private var gesture: ToolGesture? = null
    private var lastHover = 0L
    private var hoverPoint: Vec? = null
    private var downTime = 0L
    private var maxPointers = 0
    private var movedFar = false
    private var downX = 0f
    private var downY = 0f

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.isFromSource(android.view.InputDevice.SOURCE_STYLUS) || event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
            markStylus()
            lastHover = SystemClock.uptimeMillis()
            when (event.actionMasked) {
                MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> hoverPoint = state.toScene(event.x, event.y)
                MotionEvent.ACTION_HOVER_EXIT -> hoverPoint = null
            }
            layer.invalidate()
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    private fun markStylus() {
        if (!stylusSeen) { stylusSeen = true; onStylusSeen() }
    }

    private fun isStylus(ev: MotionEvent, index: Int = ev.actionIndex): Boolean {
        val t = ev.getToolType(index)
        return t == MotionEvent.TOOL_TYPE_STYLUS || t == MotionEvent.TOOL_TYPE_ERASER
    }

    private val fingersDraw: Boolean
        get() = when (stylusMode) {
            StylusMode.TouchDraws -> true
            StylusMode.PenOnly -> false
            StylusMode.Auto -> !stylusSeen
        }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downTime = ev.eventTime
                maxPointers = 1
                movedFar = false
                downX = ev.x; downY = ev.y
                val stylus = isStylus(ev, 0)
                if (stylus) markStylus()
                val palm = !stylus && SystemClock.uptimeMillis() - lastHover < 400
                mode = when {
                    stylus -> Mode.Tool
                    palm -> Mode.Ignore
                    fingersDraw -> Mode.Tool
                    // With a pen around, a finger still selects and moves what it touches
                    state.tool == Tool.Select && fingerHitsSomething(ev) -> Mode.Tool
                    else -> Mode.Navigate
                }
                if (mode == Mode.Tool) startTool(ev, stylus) else if (mode == Mode.Navigate) startNavigate(ev)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                maxPointers = max(maxPointers, ev.pointerCount)
                when (mode) {
                    // A second finger while a finger draws: it was a pinch, not a stroke
                    Mode.Tool -> if (!isStylus(ev, 0) && !isStylusGesture) {
                        cancelTool(ev)
                        mode = Mode.Navigate
                        startNavigate(ev)
                    }
                    Mode.Navigate -> startNavigate(ev)
                    else -> {}
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (hypot(ev.x - downX, ev.y - downY) > 12 * density) movedFar = true
                when (mode) {
                    Mode.Tool -> gesture?.move(ev)
                    Mode.Navigate -> navigate(ev)
                    else -> {}
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val canceled = (ev.flags and MotionEvent.FLAG_CANCELED) != 0
                when (mode) {
                    Mode.Tool -> if (canceled && ev.actionIndex == 0) { cancelTool(ev); mode = Mode.Ignore }
                    Mode.Navigate -> startNavigate(ev, excluding = ev.actionIndex)
                    else -> {}
                }
            }
            MotionEvent.ACTION_UP -> {
                val canceled = (ev.flags and MotionEvent.FLAG_CANCELED) != 0
                when (mode) {
                    Mode.Tool -> if (canceled) cancelTool(ev) else finishTool(ev)
                    Mode.Navigate -> {
                        finishNavigate()
                        // Quick two-finger tap undoes, three-finger tap redoes
                        val quick = ev.eventTime - downTime < 300 && !movedFar
                        if (quick && maxPointers == 2) { state.undo(); tick() }
                        if (quick && maxPointers == 3) { state.redo(); tick() }
                    }
                    else -> {}
                }
                mode = Mode.None
            }
            MotionEvent.ACTION_CANCEL -> {
                if (mode == Mode.Tool) cancelTool(ev)
                if (mode == Mode.Navigate) finishNavigate()
                mode = Mode.None
            }
        }
        return true
    }

    private fun tick() {
        if (haptics) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    private fun fingerHitsSomething(ev: MotionEvent): Boolean {
        val p = state.toScene(ev.x, ev.y)
        return selectionHandleAt(p) != null || topElementAt(p) != null
    }

    // ------------------------------------------------------------------ navigation

    private var navX = 0f
    private var navY = 0f
    private var navSpan = 0f
    private var navCount = 0

    private fun startNavigate(ev: MotionEvent, excluding: Int = -1) {
        cameraAnimator?.cancel()
        var sx = 0f; var sy = 0f; var n = 0
        for (i in 0 until ev.pointerCount) if (i != excluding) { sx += ev.getX(i); sy += ev.getY(i); n++ }
        if (n == 0) return
        navX = sx / n; navY = sy / n
        navSpan = span(ev, navX, navY, excluding)
        navCount = n
    }

    private fun span(ev: MotionEvent, cx: Float, cy: Float, excluding: Int = -1): Float {
        var total = 0f; var n = 0
        for (i in 0 until ev.pointerCount) if (i != excluding) { total += hypot(ev.getX(i) - cx, ev.getY(i) - cy); n++ }
        return if (n > 1) total / n else 0f
    }

    private fun navigate(ev: MotionEvent) {
        var sx = 0f; var sy = 0f
        for (i in 0 until ev.pointerCount) { sx += ev.getX(i); sy += ev.getY(i) }
        val n = ev.pointerCount
        if (n != navCount) { startNavigate(ev); return }
        val cx = sx / n; val cy = sy / n
        state.pan(cx - navX, cy - navY)
        if (n > 1) {
            val s = span(ev, cx, cy)
            if (navSpan > 0 && s > 0) state.zoomAround((s / navSpan).toDouble(), cx, cy)
            navSpan = s
        }
        navX = cx; navY = cy
        layer.invalidate()
    }

    private fun finishNavigate() = state.cameraSettled()

    private var cameraAnimator: ValueAnimator? = null

    /** Smoothly frames the whole drawing. */
    fun fitToContent(animate: Boolean = true) {
        if (width == 0) { post { fitToContent(animate) }; return }
        val from = Triple(state.scale, state.scrollX, state.scrollY)
        state.fitToContent(width, height, 64 * density)
        val to = Triple(state.scale, state.scrollX, state.scrollY)
        if (!animate) { layer.invalidate(); return }
        state.scale = from.first; state.scrollX = from.second; state.scrollY = from.third
        // Interpolate the visible center and the scale so the motion feels like one camera move
        val c0 = state.toScene(width / 2f, height / 2f)
        val c1 = Vec(width / 2.0 / to.first - to.second, height / 2.0 / to.first - to.third)
        cameraAnimator?.cancel()
        cameraAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener {
                val t = it.animatedValue as Float
                val scale = from.first * Math.pow(to.first / from.first, t.toDouble())
                val cx = c0.x + (c1.x - c0.x) * t
                val cy = c0.y + (c1.y - c0.y) * t
                state.scale = scale
                state.scrollX = width / 2.0 / scale - cx
                state.scrollY = height / 2.0 / scale - cy
                layer.invalidate()
            }
            doOnEndCompat { state.cameraSettled() }
            start()
        }
    }

    private fun ValueAnimator.doOnEndCompat(block: () -> Unit) = addListener(object : android.animation.AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: android.animation.Animator) = block()
    })

    // ------------------------------------------------------------------ tools

    private var isStylusGesture = false

    private fun startTool(ev: MotionEvent, stylus: Boolean) {
        isStylusGesture = stylus
        val eraserTip = ev.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER
        val button = stylus && (ev.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
        val tool = when {
            eraserTip -> Tool.Eraser
            button -> if (penButton == PenButton.Eraser) Tool.Eraser else Tool.Select
            else -> state.tool
        }
        if (state.editingText != null) return
        gesture = when (tool) {
            Tool.Pen -> PenGesture()
            Tool.Eraser -> EraserGesture()
            Tool.Select -> SelectGesture(forceLasso = button)
            Tool.Shapes -> ShapeGesture()
            Tool.Arrow -> ArrowGesture()
            Tool.Text -> TextGesture()
        }
        gesture?.down(ev)
        if (tool == Tool.Pen || tool == Tool.Eraser) onDrawingChanged(true)
    }

    private fun cancelTool(ev: MotionEvent) {
        gesture?.cancel(ev)
        gesture = null
        onDrawingChanged(false)
        layer.invalidate()
    }

    private fun finishTool(ev: MotionEvent) {
        gesture?.up(ev)
        gesture = null
        onDrawingChanged(false)
        layer.invalidate()
    }

    private abstract inner class ToolGesture {
        abstract fun down(ev: MotionEvent)
        abstract fun move(ev: MotionEvent)
        abstract fun up(ev: MotionEvent)
        open fun cancel(ev: MotionEvent) {}
        open fun draw(canvas: Canvas) {}

        fun scenePoint(ev: MotionEvent) = state.toScene(ev.x, ev.y)
    }

    // ---- pen: live ink, then a freedraw element ----

    private inner class PenGesture : ToolGesture() {
        private var id: InProgressStrokeId? = null
        private var pointerId = 0
        private val points = ArrayList<Vec>()
        private var anchor = Vec(0.0, 0.0)
        private val hold = Runnable { recognize() }

        override fun down(ev: MotionEvent) {
            pointerId = ev.getPointerId(0)
            points.clear()
            anchor = scenePoint(ev)
            points.add(anchor)
            latency?.start()
            latency?.sample(ev)
            scheduleHold()
            val s = if (state.penKind == PenKind.Highlighter) state.highlighterStyle else state.penStyle
            var argb = renderer.color(s.strokeColor)
            val alpha = ((s.opacity / 100.0) * ((argb ushr 24) and 0xFF)).roundToInt()
            argb = (alpha shl 24) or (argb and 0xFFFFFF)
            val family = if (state.penKind == PenKind.Highlighter) StockBrushes.marker() else StockBrushes.pressurePen()
            // perfect-freehand draws about 1.2 × (strokeWidth × 4.25) wide at a normal pressure
            val size = (s.strokeWidth * 4.25 * (if (state.penKind == PenKind.Highlighter) 1.4 else 1.15)).toFloat()
            val brush = Brush.createWithColorIntArgb(family, argb, size, 0.1f)
            id = ink.startStroke(ev, pointerId, brush, screenToScene(), Matrix())
        }

        override fun move(ev: MotionEvent) {
            val strokeId = id ?: return
            val index = ev.findPointerIndex(pointerId)
            if (index < 0) return
            ink.addToStroke(ev, pointerId, strokeId, null)
            latency?.sample(ev)
            for (h in 0 until ev.historySize) points.add(state.toScene(ev.getHistoricalX(index, h), ev.getHistoricalY(index, h)))
            val p = state.toScene(ev.getX(index), ev.getY(index))
            points.add(p)
            if (dist(p, anchor) * state.scale > 6 * density) {
                anchor = p
                scheduleHold()
            }
        }

        private fun scheduleHold() {
            removeCallbacks(hold)
            if (shapeRecognition && state.penKind == PenKind.Pen) postDelayed(hold, HOLD_MS)
        }

        /** The pen stayed still: replace the stroke with the shape it looks like, if any. */
        private fun recognize() {
            val strokeId = id ?: return
            if (gesture !== this) return
            val result = ShapeRecognizer.recognize(points) ?: return
            val pen = state.penStyle
            val base = state.style.copy(strokeColor = pen.strokeColor, opacity = pen.opacity)
            var elements = state.scene.elements
            val added: Element
            when (result) {
                is ShapeRecognizer.Closed -> {
                    val b = result.bounds
                    added = base.applyTo(Element(id = Element.newId(), type = result.kind.type, x = b.minX, y = b.minY, width = b.width, height = b.height))
                    elements = elements + added
                }
                is ShapeRecognizer.Line -> {
                    val startTarget = state.bindableAt(result.start)
                    val endTarget = state.bindableAt(result.end, exclude = startTarget?.id)
                    var s = result.start
                    var e = result.end
                    endTarget?.let { e = state.snapToOutline(it, startTarget?.center() ?: s) }
                    startTarget?.let { s = state.snapToOutline(it, endTarget?.center() ?: e) }
                    val type = if (result.arrow) ElementType.ARROW else ElementType.LINE
                    var el = base.applyTo(Element(id = Element.newId(), type = type, x = s.x, y = s.y, points = listOf(Vec(0.0, 0.0), Vec(0.0, 0.0))))
                    if (!result.arrow) el = el.copy(startArrowhead = null, endArrowhead = null)
                    else if (el.endArrowhead == null) el = el.copy(endArrowhead = "arrow")
                    added = EditorState.withAbsolutePoints(el, listOf(s, e))
                    elements = elements + added
                    if (startTarget != null || endTarget != null) elements = state.bind(elements, added.id, startTarget?.id, endTarget?.id)
                }
            }
            ink.cancelStroke(strokeId, null)
            id = null
            state.commit(elements)
            if (haptics) performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            layer.invalidate()
        }

        override fun up(ev: MotionEvent) {
            removeCallbacks(hold)
            latency?.finish()
            val strokeId = id ?: return
            ink.finishStroke(ev, pointerId, strokeId)
        }

        override fun cancel(ev: MotionEvent) {
            removeCallbacks(hold)
            id?.let { ink.cancelStroke(it, ev) }
        }
    }

    private fun screenToScene() = Matrix().apply {
        setScale((1 / state.scale).toFloat(), (1 / state.scale).toFloat())
        postTranslate((-state.scrollX).toFloat(), (-state.scrollY).toFloat())
    }

    private val pendingRemoval = HashSet<InProgressStrokeId>()

    private fun commitStrokes(strokes: Map<InProgressStrokeId, Stroke>) {
        val added = ArrayList<Element>()
        for ((_, stroke) in strokes) toFreedraw(stroke)?.let(added::add)
        if (added.isNotEmpty()) state.commit(state.scene.elements + added)
        // Keep the wet ink until the scene has drawn the same stroke, so nothing flickers
        pendingRemoval.addAll(strokes.keys)
        layer.invalidate()
    }

    private fun toFreedraw(stroke: Stroke): Element? {
        val inputs = stroke.inputs
        if (inputs.size == 0) return null
        val pts = ArrayList<Vec>()
        val pressures = ArrayList<Float>()
        var hasPressure = false
        val minStep = 0.4 / state.zoom
        for (i in 0 until inputs.size) {
            val input = inputs.get(i)
            val p = Vec(input.x.toDouble(), input.y.toDouble())
            if (pts.isNotEmpty() && dist(pts.last(), p) < minStep && i != inputs.size - 1) continue
            pts.add(p)
            if (input.hasPressure) { hasPressure = true; pressures.add(input.pressure.coerceIn(0.05f, 1f)) } else pressures.add(0.5f)
        }
        val s = if (state.penKind == PenKind.Highlighter) state.highlighterStyle else state.penStyle
        val origin = pts.first()
        val rel = pts.map { Vec(it.x - origin.x, it.y - origin.y) }
        val b = Bounds(rel.minOf { it.x }, rel.minOf { it.y }, rel.maxOf { it.x }, rel.maxOf { it.y })
        return Element(
            id = Element.newId(), type = ElementType.FREEDRAW, x = origin.x, y = origin.y, width = b.width, height = b.height,
            strokeColor = s.strokeColor, backgroundColor = "transparent", fillStyle = "solid", strokeWidth = s.strokeWidth,
            strokeStyle = "solid", roughness = 0.0, opacity = s.opacity, points = rel,
            pressures = if (hasPressure) pressures else emptyList(), simulatePressure = !hasPressure, hasLastCommittedPoint = true,
        )
    }

    // ---- eraser: whole elements the path touches ----

    private val erasing = LinkedHashSet<String>()
    private val eraserTrail = ArrayList<Vec>()

    private inner class EraserGesture : ToolGesture() {
        private var last: Vec? = null

        private val partial = state.eraserPartial

        override fun down(ev: MotionEvent) {
            erasing.clear(); eraserTrail.clear()
            if (partial) state.begin()
            val p = scenePoint(ev)
            last = p
            eraserTrail.add(p)
            collect(listOf(p))
        }

        override fun move(ev: MotionEvent) {
            for (h in 0 until ev.historySize) step(state.toScene(ev.getHistoricalX(h), ev.getHistoricalY(h)))
            step(scenePoint(ev))
            layer.invalidate()
        }

        private fun step(p: Vec) {
            val prev = last ?: p
            last = p
            eraserTrail.add(p)
            if (eraserTrail.size > 24) eraserTrail.removeAt(0)
            collect(listOf(prev, p))
        }

        private fun collect(path: List<Vec>) {
            val radius = 8 / state.zoom
            var cuts: HashMap<String, List<Element>>? = null
            for (e in state.scene.elements) {
                if (e.isDeleted || e.id in erasing || e.locked) continue
                if (intersectsPath(e, path, radius)) {
                    if (partial && e.type == ElementType.FREEDRAW && e.angle == 0.0 && e.groupIds.isEmpty()) {
                        // Only the touched part of a pen stroke goes
                        state.eraseFromFreedraw(e, path, radius)?.let { (cuts ?: HashMap<String, List<Element>>().also { cuts = it })[e.id] = it }
                        continue
                    }
                    // Erasing text inside a shape erases the shape with it
                    erasing.add(e.containerId ?: e.id)
                }
            }
            cuts?.let { c -> state.setElements(state.scene.elements.flatMap { e -> c[e.id] ?: listOf(e) }) }
        }

        override fun up(ev: MotionEvent) {
            if (erasing.isNotEmpty()) state.delete(erasing.toSet())
            if (partial) state.end()
            erasing.clear(); eraserTrail.clear()
        }

        override fun cancel(ev: MotionEvent) {
            if (partial) state.end()
            erasing.clear(); eraserTrail.clear()
        }

        override fun draw(canvas: Canvas) {
            if (eraserTrail.size < 2) return
            val path = Path()
            path.moveTo(state.toScreenX(eraserTrail[0].x), state.toScreenY(eraserTrail[0].y))
            for (p in eraserTrail.drop(1)) path.lineTo(state.toScreenX(p.x), state.toScreenY(p.y))
            overlayPaint.apply { style = Paint.Style.STROKE; color = 0x55888888; strokeWidth = 14 * density; pathEffect = null }
            canvas.drawPath(path, overlayPaint)
        }
    }

    // ---- shapes ----

    private inner class ShapeGesture : ToolGesture() {
        private var start = Vec(0.0, 0.0)
        private var element: Element? = null

        override fun down(ev: MotionEvent) {
            start = snapPoint(scenePoint(ev))
            state.begin()
            val s = state.style
            val e = s.applyTo(Element(id = Element.newId(), type = state.shapeKind.type, x = start.x, y = start.y, width = 0.0, height = 0.0))
            element = e
            state.setElements(state.scene.elements + e)
        }

        override fun move(ev: MotionEvent) {
            val e = element ?: return
            val p = snapPoint(scenePoint(ev))
            val updated = e.copy(x = min(start.x, p.x), y = min(start.y, p.y), width = abs(p.x - start.x), height = abs(p.y - start.y))
            element = updated
            state.setElements(state.scene.elements.map { if (it.id == e.id) updated else it })
        }

        override fun up(ev: MotionEvent) {
            val e = element ?: return
            var final = e
            if (e.width * state.zoom < 8 && e.height * state.zoom < 8) {
                // A tap makes a shape of a pleasant default size
                val w = if (state.shapeKind == ShapeKind.Rectangle) 140.0 else 120.0
                val h = if (state.shapeKind == ShapeKind.Rectangle) 90.0 else 100.0
                final = e.copy(x = start.x - w / 2, y = start.y - h / 2, width = w, height = h)
            }
            state.setElements(state.scene.elements.map { if (it.id == e.id) final else it })
            state.selection = setOf(final.id)
            state.end()
            tick()
        }

        override fun cancel(ev: MotionEvent) {
            val e = element ?: return
            state.setElements(state.scene.elements.filter { it.id != e.id })
            state.end()
        }
    }

    // ---- arrows and lines, bound to shapes at their ends ----

    private inner class ArrowGesture : ToolGesture() {
        private var start = Vec(0.0, 0.0)
        private var startTarget: Element? = null
        private var endTarget: Element? = null
        private var element: Element? = null

        override fun down(ev: MotionEvent) {
            start = scenePoint(ev)
            startTarget = state.bindableAt(start)
            if (startTarget == null) start = snapPoint(start)
            state.begin()
            val e = state.style.applyTo(
                Element(id = Element.newId(), type = state.linearKind.type, x = start.x, y = start.y, points = listOf(Vec(0.0, 0.0), Vec(0.0, 0.0))),
            ).let { if (state.linearKind == LinearKind.Line) it.copy(startArrowhead = null, endArrowhead = null) else it }
            element = e
            state.setElements(state.scene.elements + e)
        }

        override fun move(ev: MotionEvent) {
            val e = element ?: return
            var end = scenePoint(ev)
            endTarget = state.bindableAt(end, exclude = startTarget?.id)
            if (endTarget == null) end = snapPoint(end)
            var s = start
            endTarget?.let { end = state.snapToOutline(it, startTarget?.center() ?: s) }
            startTarget?.let { s = state.snapToOutline(it, if (endTarget != null) endTarget!!.center() else end) }
            val updated = EditorState.withAbsolutePoints(e, listOf(s, end))
            element = updated
            state.setElements(state.scene.elements.map { if (it.id == e.id) updated else it })
        }

        override fun up(ev: MotionEvent) {
            val e = element ?: return
            if (hypot(e.width, e.height) * state.zoom < 10) {
                state.setElements(state.scene.elements.filter { it.id != e.id })
                state.end()
                return
            }
            var elements = state.scene.elements
            if (startTarget != null || endTarget != null) elements = state.bind(elements, e.id, startTarget?.id, endTarget?.id)
            state.setElements(elements)
            state.end()
            tick()
        }

        override fun cancel(ev: MotionEvent) {
            val e = element ?: return
            state.setElements(state.scene.elements.filter { it.id != e.id })
            state.end()
        }

        override fun draw(canvas: Canvas) {
            for (t in listOfNotNull(startTarget, endTarget)) drawOutline(canvas, t, accentColor, 2.5f)
        }
    }

    // ---- text ----

    private inner class TextGesture : ToolGesture() {
        private var p = Vec(0.0, 0.0)
        override fun down(ev: MotionEvent) { p = scenePoint(ev) }
        override fun move(ev: MotionEvent) {}
        override fun up(ev: MotionEvent) { startTextAt(p) }
    }

    fun startTextAt(p: Vec) {
        val hit = topElementAt(p)
        val s = state.style
        when {
            hit != null && hit.isText -> { onEditText(hit); return }
            hit != null && hit.type in ElementType.shapes -> {
                val bound = hit.boundElements.orEmpty().firstOrNull { it.type == "text" }?.let { b -> state.scene.byId(b.id) }
                if (bound != null && !bound.isDeleted) { onEditText(bound); return }
                val t = Element(
                    id = Element.newId(), type = ElementType.TEXT, x = hit.center().x, y = hit.center().y,
                    strokeColor = s.strokeColor, opacity = s.opacity, fontFamily = s.fontFamily, fontSize = s.fontSize,
                    textAlign = "center", verticalAlign = "middle", containerId = hit.id, roughness = 0.0, strokeWidth = 2.0,
                )
                onEditText(t)
            }
            else -> {
                val lineHeight = s.fontSize * 1.25
                val t = Element(
                    id = Element.newId(), type = ElementType.TEXT, x = p.x, y = p.y - lineHeight / 2,
                    strokeColor = s.strokeColor, opacity = s.opacity, fontFamily = s.fontFamily, fontSize = s.fontSize,
                    textAlign = s.textAlign, verticalAlign = "top", roughness = 0.0, strokeWidth = 2.0,
                )
                onEditText(t)
            }
        }
    }

    // ---- select: tap, move, lasso, resize, rotate, edit points ----

    private sealed interface Handle
    private data class Corner(val index: Int) : Handle
    private data object Rotation : Handle
    private data class PointHandle(val index: Int) : Handle

    /** The selection frame: an unrotated box in its own frame, its rotation and center. */
    private data class Frame(val box: Bounds, val angle: Double) {
        val center get() = box.center
        fun corners() = listOf(Vec(box.minX, box.minY), Vec(box.maxX, box.minY), Vec(box.maxX, box.maxY), Vec(box.minX, box.maxY)).map { rotate(it, center, angle) }
        fun rotationHandle(offset: Double) = rotate(Vec(center.x, box.minY - offset), center, angle)
    }

    private fun selectionFrame(): Frame? {
        val sel = state.selectedElements
        if (sel.isEmpty()) return null
        if (sel.size == 1) {
            val e = sel[0]
            return Frame(e.localBounds(), e.angle)
        }
        return state.selectionBounds()?.let { Frame(it, 0.0) }
    }

    private val handleRadius get() = 14.0 * density / state.scale

    private fun singleLinear(): Element? = state.selectedElements.singleOrNull()?.takeIf { it.isLinear }

    private fun selectionHandleAt(p: Vec): Handle? {
        singleLinear()?.let { e ->
            e.points.forEachIndexed { i, pt -> if (dist(rotate(Vec(e.x + pt.x, e.y + pt.y), e.center(), e.angle), p) < handleRadius * 1.4) return PointHandle(i) }
            return null
        }
        val f = selectionFrame() ?: return null
        if (state.selectedElements.any { it.locked }) return null
        if (dist(f.rotationHandle(28 * density / state.scale), p) < handleRadius * 1.4) return Rotation
        f.corners().forEachIndexed { i, c -> if (dist(c, p) < handleRadius * 1.4) return Corner(i) }
        return null
    }

    private fun topElementAt(p: Vec): Element? {
        val tolerance = 10.0 / state.zoom
        val hit = state.scene.elements.asReversed().firstOrNull { !it.isDeleted && hitTest(it, p, tolerance) } ?: return null
        return hit.containerId?.let { state.scene.byId(it) } ?: hit
    }

    private fun withGroup(e: Element): Set<String> {
        val group = e.groupIds.lastOrNull() ?: return setOf(e.id)
        return state.scene.elements.filter { !it.isDeleted && group in it.groupIds }.map { it.id }.toSet()
    }

    private var lasso: ArrayList<Vec>? = null
    private var lastTap = 0L
    private var lastTapId: String? = null

    private inner class SelectGesture(private val forceLasso: Boolean) : ToolGesture() {
        private var start = Vec(0.0, 0.0)
        private var origin: List<Element> = emptyList()
        private var kind = 0 // 1 move, 2 lasso, 3 corner, 4 rotate, 5 point
        private var handle: Handle? = null
        private var frame: Frame? = null
        private var moved = false
        private var tapped: Element? = null

        override fun down(ev: MotionEvent) {
            start = scenePoint(ev)
            origin = state.scene.elements
            handle = if (forceLasso) null else selectionHandleAt(start)
            frame = selectionFrame()
            val h = handle
            when {
                h is PointHandle -> { kind = 5; state.begin() }
                h is Corner -> { kind = 3; state.begin() }
                h == Rotation -> { kind = 4; state.begin() }
                else -> {
                    val hit = if (forceLasso) null else topElementAt(start)
                    tapped = hit
                    if (hit != null && !hit.locked) {
                        if (hit.id !in state.selection) state.selection = withGroup(hit)
                        kind = 1
                        state.begin()
                    } else {
                        kind = 2
                        lasso = arrayListOf(start)
                    }
                }
            }
            layer.invalidate()
        }

        override fun move(ev: MotionEvent) {
            val p = scenePoint(ev)
            if (!moved && dist(p, start) * state.zoom < 4) return
            moved = true
            when (kind) {
                1 -> {
                    var dx = p.x - start.x
                    var dy = p.y - start.y
                    if (state.snapToGrid) {
                        // The selection's corner lands on the grid
                        origin.filter { it.id in state.selection }.map { rotatedBounds(it) }.reduceOrNull { a, b -> a.union(b) }?.let { b ->
                            dx = snap(b.minX + dx, GRID) - b.minX
                            dy = snap(b.minY + dy, GRID) - b.minY
                        }
                    }
                    state.moveFrom(origin, state.selection, dx, dy)
                }
                2 -> {
                    for (h in 0 until ev.historySize) lasso?.add(state.toScene(ev.getHistoricalX(h), ev.getHistoricalY(h)))
                    lasso?.add(p)
                }
                3 -> resize(p)
                4 -> rotateTo(p)
                5 -> movePoint(p)
            }
            layer.invalidate()
        }

        private fun resize(p: Vec) {
            val f = frame ?: return
            val corner = (handle as Corner).index
            val opposite = (corner + 2) % 4
            val sel = origin.filter { it.id in state.selection }
            val keepAspect = sel.size > 1 || sel.any { it.isText || it.type == ElementType.IMAGE }
            val localP = rotate(p, f.center, -f.angle)
            val cornersLocal = listOf(Vec(f.box.minX, f.box.minY), Vec(f.box.maxX, f.box.minY), Vec(f.box.maxX, f.box.maxY), Vec(f.box.minX, f.box.maxY))
            val anchor = cornersLocal[opposite]
            val dragged = cornersLocal[corner]
            val ow = dragged.x - anchor.x
            val oh = dragged.y - anchor.y
            var sx = if (abs(ow) < 1e-6) 1.0 else (localP.x - anchor.x) / ow
            var sy = if (abs(oh) < 1e-6) 1.0 else (localP.y - anchor.y) / oh
            if (keepAspect) { val k = max(sx, sy).coerceAtLeast(0.05); sx = k; sy = k }
            if (f.angle == 0.0) {
                state.scaleFrom(origin, state.selection, anchor, sx, sy)
            } else {
                // One rotated element: resize in its own frame, then keep the anchor corner in place
                val e = sel.single()
                val worldAnchor = rotate(anchor, f.center, f.angle)
                state.scaleFrom(origin, state.selection, anchor, sx, sy)
                val now = state.scene.byId(e.id) ?: return
                val nb = now.localBounds()
                val nc = nb.center
                val newAnchorLocal = Vec(if (anchor.x == f.box.minX) nb.minX else nb.maxX, if (anchor.y == f.box.minY) nb.minY else nb.maxY)
                val newAnchorWorld = rotate(newAnchorLocal, nc, f.angle)
                val dx = worldAnchor.x - newAnchorWorld.x
                val dy = worldAnchor.y - newAnchorWorld.y
                state.moveFrom(state.scene.elements, state.selection, dx, dy)
            }
        }

        private fun rotateTo(p: Vec) {
            val f = frame ?: return
            val c = f.center
            var delta = atan2(p.y - c.y, p.x - c.x) - atan2(start.y - c.y, start.x - c.x)
            // Snap to 15° steps when close
            val target = f.angle + delta
            val step = Math.PI / 12
            val snapped = Math.round(target / step) * step
            if (abs(snapped - target) < Math.toRadians(4.0)) delta = snapped - f.angle
            state.rotateFrom(origin, state.selection, c, delta)
        }

        private fun movePoint(p: Vec) {
            val e = origin.firstOrNull { it.id in state.selection } ?: return
            val index = (handle as PointHandle).index
            val local = rotate(p, e.center(), -e.angle)
            val abs = e.points.map { Vec(e.x + it.x, e.y + it.y) }.toMutableList()
            abs[index] = local
            var updated = EditorState.withAbsolutePoints(e, abs)
            val isEnd = index == 0 || index == abs.lastIndex
            var elements = state.scene.elements.map { if (it.id == e.id) updated else it }
            if (isEnd && e.angle == 0.0) {
                val target = state.bindableAt(p, exclude = e.id)
                if (target != null) {
                    val other = if (index == 0) abs[1] else abs[abs.size - 2]
                    abs[index] = state.snapToOutline(target, other)
                    updated = EditorState.withAbsolutePoints(e, abs)
                }
                updated = if (index == 0) {
                    updated.copy(startBinding = target?.let { dev.martinvergara.pizarra.scene.Binding(it.id, 0.0, 4.0) })
                } else {
                    updated.copy(endBinding = target?.let { dev.martinvergara.pizarra.scene.Binding(it.id, 0.0, 4.0) })
                }
                elements = elements.map { if (it.id == e.id) updated else it }
                if (target != null) elements = state.bind(elements, e.id, updated.startBinding?.elementId, updated.endBinding?.elementId)
            }
            state.setElements(elements)
        }

        override fun up(ev: MotionEvent) {
            when (kind) {
                1, 3, 4, 5 -> if (moved) state.finishTransform(origin) else {
                    state.end()
                    if (kind == 1) handleTap()
                }
                2 -> {
                    val path = lasso.orEmpty()
                    lasso = null
                    if (!moved || path.size < 3) {
                        state.selection = emptySet()
                    } else {
                        val inside = state.scene.elements.filter { !it.isDeleted && it.containerId == null && insideLasso(it, path) }
                        state.selection = inside.flatMap { withGroup(it) }.toSet()
                        if (inside.isNotEmpty()) tick()
                    }
                }
            }
            layer.invalidate()
        }

        private fun handleTap() {
            val hit = tapped ?: return
            val now = SystemClock.uptimeMillis()
            // Second tap on the same element: edit its text
            if (lastTapId == hit.id && now - lastTap < 400) {
                if (hit.isText) onEditText(hit)
                else if (hit.type in ElementType.shapes) startTextAt(hit.center())
                lastTapId = null
            } else {
                lastTapId = hit.id
                lastTap = now
                state.selection = withGroup(hit)
            }
        }

        override fun cancel(ev: MotionEvent) {
            lasso = null
            if (kind != 2) { state.setElements(origin); state.end() }
        }

        override fun draw(canvas: Canvas) {
            val path = lasso ?: return
            if (path.size < 2) return
            val p = Path()
            p.moveTo(state.toScreenX(path[0].x), state.toScreenY(path[0].y))
            for (pt in path.drop(1)) p.lineTo(state.toScreenX(pt.x), state.toScreenY(pt.y))
            overlayPaint.apply { style = Paint.Style.FILL; color = (accentColor and 0xFFFFFF) or 0x18000000; pathEffect = null }
            canvas.drawPath(p, overlayPaint)
            overlayPaint.apply { style = Paint.Style.STROKE; color = accentColor; strokeWidth = 1.5f * density; pathEffect = DashPathEffect(floatArrayOf(6 * density, 5 * density), 0f) }
            canvas.drawPath(p, overlayPaint)
        }
    }

    // ------------------------------------------------------------------ drawing

    private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun drawOutline(canvas: Canvas, e: Element, color: Int, width: Float) {
        val b = e.localBounds().inflate(4 / state.zoom)
        canvas.save()
        canvas.rotate(Math.toDegrees(e.angle).toFloat(), state.toScreenX(e.center().x), state.toScreenY(e.center().y))
        overlayPaint.apply { style = Paint.Style.STROKE; this.color = color; strokeWidth = width * density / 1.5f; pathEffect = null }
        canvas.drawRoundRect(RectF(state.toScreenX(b.minX), state.toScreenY(b.minY), state.toScreenX(b.maxX), state.toScreenY(b.maxY)), 6 * density, 6 * density, overlayPaint)
        canvas.restore()
    }

    private inner class SceneLayer(context: Context) : View(context) {
        override fun onDraw(canvas: Canvas) {
            val bg = backgroundColorOverride ?: renderer.background(state.scene)
            canvas.drawColor(bg)
            if (showGrid) drawGrid(canvas, bg)

            val scene = state.scene
            val editing = state.editingText
            canvas.save()
            canvas.scale(state.scale.toFloat(), state.scale.toFloat())
            canvas.translate(state.scrollX.toFloat(), state.scrollY.toFloat())
            val visible = RectF((-state.scrollX).toFloat(), (-state.scrollY).toFloat(), (width / state.scale - state.scrollX).toFloat(), (height / state.scale - state.scrollY).toFloat())
            renderer.draw(canvas, scene, visible, skip = setOfNotNull(editing?.id), dimmed = erasing)
            if (editing != null && editing.text.isNotEmpty()) renderer.drawElement(canvas, editing, 1f, editing.containerId?.let { scene.byId(it) })
            canvas.restore()

            drawSelection(canvas)
            gesture?.draw(canvas)
            drawHover(canvas)
            latency?.summary?.let { text ->
                overlayPaint.apply { style = Paint.Style.FILL; color = 0xCC888888.toInt(); textSize = 12 * density; pathEffect = null }
                canvas.drawText(text, 16 * density, rootWindowInsets?.systemWindowInsetTop?.plus(20 * density) ?: (48 * density), overlayPaint)
            }
            renderer.trim(scene)

            if (pendingRemoval.isNotEmpty()) {
                val ids = pendingRemoval.toSet()
                pendingRemoval.clear()
                postOnAnimation { ink.removeFinishedStrokes(ids) }
            }
        }

        private fun drawGrid(canvas: Canvas, bg: Int) {
            var step = 20 * state.scale
            while (step < 12 * density) step *= 5
            val luminance = (Colors.argb(255, (bg shr 16) and 0xFF, (bg shr 8) and 0xFF, bg and 0xFF) and 0xFF)
            gridPaint.color = if (luminance < 128) 0x33FFFFFF else gridColor
            val r = (1.2f * density).coerceAtMost((step / 8).toFloat())
            val ox = ((state.scrollX * state.scale) % step + step) % step
            val oy = ((state.scrollY * state.scale) % step + step) % step
            var x = ox
            while (x < width) {
                var y = oy
                while (y < height) {
                    canvas.drawCircle(x.toFloat(), y.toFloat(), r, gridPaint)
                    y += step
                }
                x += step
            }
        }

        private fun drawSelection(canvas: Canvas) {
            val sel = state.selectedElements
            if (sel.isEmpty() || state.editingText != null) return
            val hr = 6f * density
            handlePaint.strokeWidth = 1.5f * density
            fun handle(x: Float, y: Float) {
                handlePaint.style = Paint.Style.FILL; handlePaint.color = 0xFFFFFFFF.toInt()
                canvas.drawCircle(x, y, hr, handlePaint)
                handlePaint.style = Paint.Style.STROKE; handlePaint.color = accentColor
                canvas.drawCircle(x, y, hr, handlePaint)
            }
            val linear = sel.singleOrNull()?.takeIf { it.isLinear }
            if (linear != null) {
                drawOutline(canvas, linear, (accentColor and 0xFFFFFF) or 0x66000000, 1.5f)
                for (pt in linear.points) {
                    val w = rotate(Vec(linear.x + pt.x, linear.y + pt.y), linear.center(), linear.angle)
                    handle(state.toScreenX(w.x), state.toScreenY(w.y))
                }
                return
            }
            if (sel.size > 1) for (e in sel) drawOutline(canvas, e, (accentColor and 0xFFFFFF) or 0x55000000, 1f)
            val f = selectionFrame() ?: return
            val pad = 6 / state.zoom
            val frame = Frame(f.box.inflate(pad), f.angle)
            val corners = frame.corners().map { floatArrayOf(state.toScreenX(it.x), state.toScreenY(it.y)) }
            val path = Path().apply {
                moveTo(corners[0][0], corners[0][1])
                for (c in corners.drop(1)) lineTo(c[0], c[1])
                close()
            }
            overlayPaint.apply { style = Paint.Style.STROKE; color = accentColor; strokeWidth = 1.5f * density; pathEffect = null }
            canvas.drawPath(path, overlayPaint)
            if (sel.any { it.locked }) return
            val topMid = rotate(Vec(frame.center.x, frame.box.minY), frame.center, frame.angle)
            val rot = Frame(f.box, f.angle).rotationHandle(28 * density / state.scale)
            canvas.drawLine(state.toScreenX(topMid.x), state.toScreenY(topMid.y), state.toScreenX(rot.x), state.toScreenY(rot.y), overlayPaint)
            for (c in corners) handle(c[0], c[1])
            handle(state.toScreenX(rot.x), state.toScreenY(rot.y))
        }

        private fun drawHover(canvas: Canvas) {
            val p = hoverPoint ?: return
            if (SystemClock.uptimeMillis() - lastHover > 1500) return
            val x = state.toScreenX(p.x)
            val y = state.toScreenY(p.y)
            overlayPaint.pathEffect = null
            when (state.tool) {
                Tool.Pen -> {
                    val s = if (state.penKind == PenKind.Highlighter) state.highlighterStyle else state.penStyle
                    val r = max(2.0, s.strokeWidth * 4.25 * 0.6 * state.scale).toFloat()
                    overlayPaint.apply { style = Paint.Style.FILL; color = (renderer.color(s.strokeColor) and 0xFFFFFF) or 0x66000000 }
                    canvas.drawCircle(x, y, r, overlayPaint)
                }
                Tool.Eraser -> {
                    overlayPaint.apply { style = Paint.Style.STROKE; color = 0x99888888.toInt(); strokeWidth = 1.5f * density }
                    canvas.drawCircle(x, y, (8 * state.zoom * density / state.zoom).toFloat() * 1.0f + 6 * density, overlayPaint)
                }
                else -> {
                    overlayPaint.apply { style = Paint.Style.FILL; color = (accentColor and 0xFFFFFF) or 0x55000000 }
                    canvas.drawCircle(x, y, 3 * density, overlayPaint)
                }
            }
        }
    }

    @Suppress("unused")
    private fun snap(v: Double, step: Double) = floor(v / step + 0.5) * step

    private fun snapPoint(p: Vec) = if (state.snapToGrid) Vec(snap(p.x, GRID), snap(p.y, GRID)) else p

    private companion object {
        const val GRID = 20.0
        const val HOLD_MS = 550L
    }
}
