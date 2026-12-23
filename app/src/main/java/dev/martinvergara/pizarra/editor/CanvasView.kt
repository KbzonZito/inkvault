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
import dev.martinvergara.pizarra.render.Contrast
import dev.martinvergara.pizarra.render.SceneRenderer
import dev.martinvergara.pizarra.scene.Bounds
import dev.martinvergara.pizarra.scene.Element
import dev.martinvergara.pizarra.scene.ElementType
import dev.martinvergara.pizarra.scene.Vec
import dev.martinvergara.pizarra.scene.dist
import dev.martinvergara.pizarra.scene.hitTest
import dev.martinvergara.pizarra.scene.insideLasso
import dev.martinvergara.pizarra.scene.touchesLasso
import dev.martinvergara.pizarra.scene.intersectsPath
import dev.martinvergara.pizarra.scene.rotate
import dev.martinvergara.pizarra.scene.rotatedBounds
import dev.martinvergara.pizarra.settings.Paper
import dev.martinvergara.pizarra.settings.Pattern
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
    /** The paper drawings without a color of their own are shown on. Never saved with them. */
    var paper: Paper = Paper.White
        set(value) { if (field != value) { field = value; layer.invalidate() } }
    var pattern = Pattern.Dots
        set(value) { if (field != value) { field = value; layer.invalidate() } }
    var accentColor = 0xFF2E3192.toInt()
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
        // A physical keyboard types into the selected shape
        isFocusable = true
        isFocusableInTouchMode = true
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (state.editingText == null && shortcut(keyCode, event)) { layer.invalidate(); return true }
        val ch = event.unicodeChar
        if (state.editingText == null && ch != 0 && !Character.isISOControl(ch) && !event.isCtrlPressed && !event.isAltPressed) {
            val target = state.selectedElements.singleOrNull()?.takeIf { it.type in ElementType.shapes || it.isLinear }
            if (target != null) {
                val bound = target.boundElements.orEmpty().firstOrNull { it.type == "text" }?.let { state.scene.byId(it.id) }?.takeUnless { it.isDeleted }
                if (bound != null) onEditText(bound.copy(originalText = bound.originalText + String(Character.toChars(ch))))
                else newTextIn(target)?.let { t -> onEditText(t.copy(text = String(Character.toChars(ch)), originalText = String(Character.toChars(ch)))) }
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    fun redraw() = layer.invalidate()

    /** Keyboard shortcuts, the same as Excalidraw's, for a tablet with a keyboard. */
    private fun shortcut(keyCode: Int, e: android.view.KeyEvent): Boolean {
        if (e.isCtrlPressed || e.isMetaPressed) {
            when (keyCode) {
                android.view.KeyEvent.KEYCODE_Z -> { if (e.isShiftPressed) state.redo() else state.undo(); return true }
                android.view.KeyEvent.KEYCODE_Y -> { state.redo(); return true }
                android.view.KeyEvent.KEYCODE_A -> { state.tool = Tool.Select; state.selectAll(); return true }
                android.view.KeyEvent.KEYCODE_D -> { state.duplicateSelection(); return true }
                android.view.KeyEvent.KEYCODE_G -> { if (e.isShiftPressed) state.ungroup() else state.group(); return true }
                android.view.KeyEvent.KEYCODE_C, android.view.KeyEvent.KEYCODE_X -> {
                    val json = state.selectionAsClipboard() ?: return true
                    context.getSystemService(android.content.ClipboardManager::class.java)
                        .setPrimaryClip(android.content.ClipData.newPlainText("Excalidraw", json))
                    if (keyCode == android.view.KeyEvent.KEYCODE_X) state.deleteSelection()
                    return true
                }
                android.view.KeyEvent.KEYCODE_V -> {
                    val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                    val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString() ?: return true
                    if (state.paste(text, state.toScene(width / 2f, height / 2f))) state.tool = Tool.Select
                    return true
                }
            }
            return false
        }
        when (keyCode) {
            android.view.KeyEvent.KEYCODE_FORWARD_DEL, android.view.KeyEvent.KEYCODE_DEL -> {
                if (state.selection.isEmpty()) return false
                state.deleteSelection(); return true
            }
            android.view.KeyEvent.KEYCODE_ESCAPE -> { if (state.selection.isEmpty()) return false; state.selection = emptySet(); return true }
        }
        // Tool letters, unless a selected shape is waiting for text
        if (state.selectedElements.any { it.type in ElementType.shapes || it.isLinear }) return false
        val tool = when (keyCode) {
            android.view.KeyEvent.KEYCODE_V -> Tool.Select
            android.view.KeyEvent.KEYCODE_P -> Tool.Pen
            android.view.KeyEvent.KEYCODE_R -> Tool.Shapes.also { state.shapeKind = ShapeKind.Rectangle }
            android.view.KeyEvent.KEYCODE_O -> Tool.Shapes.also { state.shapeKind = ShapeKind.Ellipse }
            android.view.KeyEvent.KEYCODE_D -> Tool.Shapes.also { state.shapeKind = ShapeKind.Diamond }
            android.view.KeyEvent.KEYCODE_A -> Tool.Arrow.also { state.linearKind = LinearKind.Arrow }
            android.view.KeyEvent.KEYCODE_L -> Tool.Arrow.also { state.linearKind = LinearKind.Line }
            android.view.KeyEvent.KEYCODE_T -> Tool.Text
            android.view.KeyEvent.KEYCODE_E -> Tool.Eraser
            else -> return false
        }
        state.tool = tool
        state.selection = emptySet()
        tick()
        return true
    }

    // ------------------------------------------------------------------ input routing

    private enum class Mode { None, Tool, Navigate, Ignore }

    private var mode = Mode.None
    private var gesture: ToolGesture? = null
    private var lastHover = 0L
    private var lastButtonPress = 0L

    /** Double press of the pen's button while hovering undoes. */
    var penDoubleUndo = true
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
                MotionEvent.ACTION_BUTTON_PRESS -> if (event.actionButton == MotionEvent.BUTTON_STYLUS_PRIMARY && penDoubleUndo) {
                    // Two presses of the pen's button in the air undo, without reaching for the screen
                    val now = SystemClock.uptimeMillis()
                    if (now - lastButtonPress < 450) {
                        lastButtonPress = 0L
                        if (state.canUndo) { state.undo(); tick() }
                    } else lastButtonPress = now
                }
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
                if (!palm) requestFocus()
                // The small link badge on an element opens the note or page it links to
                if (!palm && state.editingText == null) linkBadgeAt(ev.x, ev.y)?.let { link ->
                    mode = Mode.Ignore
                    gesture = null
                    fingerTap = null
                    pendingLink = link
                    return true
                }
                pendingLink = null
                val quick = if (palm || state.editingText != null) null else quickCreateAt(state.toScene(ev.x, ev.y))
                if (quick != null) {
                    mode = Mode.Tool
                    isStylusGesture = stylus
                    gesture = QuickCreateGesture(quick).also { it.down(ev) }
                    fingerTap = null
                    return true
                }
                mode = when {
                    // A drawing from a newer plugin version opens read-only until you choose to edit it
                    state.readOnly -> if (palm) Mode.Ignore else Mode.Navigate
                    stylus -> Mode.Tool
                    palm -> Mode.Ignore
                    fingersDraw -> Mode.Tool
                    // With a pen around, a finger grabs the selection (its body or its handles) in any tool
                    fingerGrabsSelection(ev) -> Mode.Tool
                    else -> Mode.Navigate
                }
                fingerTap = if (!stylus && mode == Mode.Navigate) topElementAt(state.toScene(ev.x, ev.y)) ?: NoElement else null
                when {
                    mode == Mode.Tool && !stylus && !fingersDraw -> { isStylusGesture = false; gesture = SelectGesture(forceLasso = false, finger = true).also { it.down(ev) } }
                    mode == Mode.Tool -> startTool(ev, stylus)
                    mode == Mode.Navigate -> startNavigate(ev)
                }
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
                pendingLink?.let { link ->
                    pendingLink = null
                    if (!canceled && hypot(ev.x - downX, ev.y - downY) < 24 * density) onOpenLink?.invoke(link)
                }
                when (mode) {
                    Mode.Tool -> if (canceled) cancelTool(ev) else finishTool(ev)
                    Mode.Navigate -> {
                        finishNavigate()
                        // Quick two-finger tap undoes, three-finger tap redoes
                        val quick = ev.eventTime - downTime < 300 && !movedFar
                        if (quick && maxPointers == 2) { state.undo(); tick() }
                        if (quick && maxPointers == 3) { state.redo(); tick() }
                        // A finger tap selects what it touched, or clears the selection on empty canvas
                        val tapped = fingerTap
                        if (quick && maxPointers == 1 && tapped != null && state.editingText == null) fingerSelect(tapped)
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

    var onOpenLink: ((String) -> Unit)? = null

    /** Pressure response (Ajustes): below 1 a light touch is already thick, above 1 it takes more force. */
    var pressureGamma = 1f

    private fun curve(p: Float): Float = if (pressureGamma == 1f) p else Math.pow(p.coerceIn(0f, 1f).toDouble(), pressureGamma.toDouble()).toFloat()
    private var pendingLink: String? = null

    /** Screen position of each linked element's badge: its top-right corner. */
    private fun linkBadges(): List<Pair<Element, android.graphics.PointF>> {
        val out = ArrayList<Pair<Element, android.graphics.PointF>>()
        for (e in state.scene.elements) {
            if (e.isDeleted || e.link == null) continue
            val b = rotatedBounds(e)
            out.add(e to android.graphics.PointF(state.toScreenX(b.maxX) + 4 * density, state.toScreenY(b.minY) - 4 * density))
        }
        return out
    }

    private fun linkBadgeAt(x: Float, y: Float): String? =
        linkBadges().lastOrNull { (_, p) -> hypot(p.x - x, p.y - y) < 18 * density }?.first?.link

    private fun drawLinkBadges(canvas: Canvas) {
        for ((_, p) in linkBadges()) {
            if (p.x < -20 || p.y < -20 || p.x > width + 20 || p.y > height + 20) continue
            overlayPaint.apply { style = Paint.Style.FILL; color = accentColor; pathEffect = null }
            canvas.drawCircle(p.x, p.y, 10 * density, overlayPaint)
            // Two chain links
            overlayPaint.apply { style = Paint.Style.STROKE; color = 0xFFFFFFFF.toInt(); strokeWidth = 1.6f * density; strokeCap = Paint.Cap.ROUND }
            val r = 2.6f * density
            canvas.save()
            canvas.rotate(-45f, p.x, p.y)
            canvas.drawRoundRect(p.x - 5.5f * density, p.y - r, p.x + 0.5f * density, p.y + r, r, r, overlayPaint)
            canvas.drawRoundRect(p.x - 0.5f * density, p.y - r, p.x + 5.5f * density, p.y + r, r, r, overlayPaint)
            canvas.restore()
        }
    }

    /** Marker for a finger tap on empty canvas. */
    private val NoElement = Element(id = "", type = ElementType.RECTANGLE)
    private var fingerTap: Element? = null

    /** A finger on a selected element or one of its handles moves or reshapes it. */
    private fun fingerGrabsSelection(ev: MotionEvent): Boolean {
        if (state.selection.isEmpty() || state.editingText != null) return false
        val p = state.toScene(ev.x, ev.y)
        if (selectionHandleAt(p) != null) return true
        val hit = topElementAt(p) ?: return false
        return hit.id in state.selection && !hit.locked
    }

    private fun fingerSelect(hit: Element) {
        if (hit === NoElement) {
            if (state.selection.isNotEmpty()) { state.selection = emptySet(); layer.invalidate() }
            return
        }
        val now = SystemClock.uptimeMillis()
        if (lastTapId == hit.id && now - lastTap < 400) {
            // Double tap: write in it
            lastTapId = null
            if (hit.isText) onEditText(hit) else if (hit.type in ElementType.shapes || hit.isLinear) writeIn(hit)
        } else {
            lastTapId = hit.id
            lastTap = now
            state.selection = withGroup(hit)
            tick()
        }
        layer.invalidate()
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
    /** Pixels the bar covers at the bottom; "fit" centers the drawing above it. */
    var reserved = 0f
    private var framed = false

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Framed before the first frame, so the drawing is never seen jumping into place
        if (!framed && w > 0) { framed = true; fitToContent(animate = false) }
    }

    fun fitToContent(animate: Boolean = true) {
        if (width == 0) { post { fitToContent(animate) }; return }
        val from = Triple(state.scale, state.scrollX, state.scrollY)
        state.fitToContent(width, height, 64 * density, reserved)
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
        // The selection's handles work with any tool, so a new shape can be resized right away
        if (tool != Tool.Select && tool != Tool.Eraser && state.selection.isNotEmpty()) {
            if (selectionHandleAt(state.toScene(ev.x, ev.y)) != null) {
                gesture = SelectGesture(forceLasso = false).also { it.down(ev) }
                return
            }
            state.selection = emptySet()
        }
        gesture = when (tool) {
            Tool.Pen -> if (state.ruler || ev.metaState and android.view.KeyEvent.META_SHIFT_ON != 0) RulerGesture() else PenGesture()
            Tool.Eraser -> if (state.eraserLasso && !eraserTip && !button) EraserLassoGesture() else EraserGesture()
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

    private fun penWidthFactor() = when (state.penKind) { PenKind.Pen -> 1.15; PenKind.Pencil -> 1.0; PenKind.Highlighter -> 1.4 }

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
            val s = state.currentPenStyle
            var argb = renderer.penColor(s.strokeColor, s.opacity)
            val alpha = (renderer.penOpacity(s.opacity).coerceAtMost(1.0) * ((argb ushr 24) and 0xFF)).roundToInt()
            argb = (alpha shl 24) or (argb and 0xFFFFFF)
            val family = if (state.penKind == PenKind.Pen) StockBrushes.pressurePen() else StockBrushes.marker()
            // perfect-freehand draws about 1.2 × (strokeWidth × 4.25) wide at a normal pressure
            val size = (s.strokeWidth * 4.25 * penWidthFactor()).toFloat()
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
            if (shapeRecognition && state.penKind != PenKind.Highlighter) postDelayed(hold, HOLD_MS)
        }

        /** The pen stayed still: replace the stroke with the shape it looks like, if any. */
        private fun recognize() {
            val strokeId = id ?: return
            if (gesture !== this) return
            val result = ShapeRecognizer.recognize(points) ?: return
            val pen = state.currentPenStyle
            val base = state.style.copy(strokeColor = pen.strokeColor, opacity = pen.opacity)
            var elements = state.scene.elements
            val added: Element
            when (result) {
                is ShapeRecognizer.Closed -> {
                    val b = result.bounds
                    added = base.applyTo(Element(id = Element.newId(), type = result.kind.type, x = b.minX, y = b.minY, width = b.width, height = b.height))
                    elements = elements + added
                }
                is ShapeRecognizer.Polygon -> {
                    // Excalidraw draws a line whose last point meets the first as a closed shape
                    val ring = result.corners + result.corners.first()
                    val line = base.applyTo(Element(id = Element.newId(), type = ElementType.LINE, x = ring[0].x, y = ring[0].y, points = listOf(Vec(0.0, 0.0), Vec(0.0, 0.0))))
                        .copy(startArrowhead = null, endArrowhead = null, roundness = null)
                    added = EditorState.withAbsolutePoints(line, ring)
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

    /** A straight pen stroke from where the pen lands to where it lifts. */
    private inner class RulerGesture : ToolGesture() {
        private var start = Vec(0.0, 0.0)
        private var element: Element? = null

        override fun down(ev: MotionEvent) {
            start = snapPoint(scenePoint(ev))
            state.begin()
        }

        override fun move(ev: MotionEvent) {
            val end = EditorState.ruled(start, snapPoint(scenePoint(ev)))
            val before = element
            if (before == null && dist(start, end) * state.scale < 4 * density) return
            val s = state.currentPenStyle
            // Enough points for the partial eraser to cut it like any other stroke
            val n = (dist(start, end) / 8).toInt().coerceIn(2, 200)
            val points = (0..n).map { Vec((end.x - start.x) * it / n, (end.y - start.y) * it / n) }
            val line = Element(
                id = before?.id ?: Element.newId(), type = ElementType.FREEDRAW, x = start.x, y = start.y,
                width = abs(end.x - start.x), height = abs(end.y - start.y),
                strokeColor = s.strokeColor, backgroundColor = "transparent", fillStyle = "solid", strokeWidth = s.strokeWidth,
                strokeStyle = "solid", roughness = 0.0, opacity = s.opacity, points = points,
                pressures = List(points.size) { 0.5f }, simulatePressure = false, hasLastCommittedPoint = true,
            )
            element = line
            state.setElements(if (before == null) state.scene.elements + line else state.scene.elements.map { if (it.id == line.id) line else it })
        }

        override fun up(ev: MotionEvent) {
            state.end()
            if (element != null) tick()
        }

        override fun cancel(ev: MotionEvent) {
            element?.let { e -> state.setElements(state.scene.elements.filter { it.id != e.id }) }
            state.end()
        }
    }

    private fun screenToScene() = Matrix().apply {
        setScale((1 / state.scale).toFloat(), (1 / state.scale).toFloat())
        postTranslate((-state.scrollX).toFloat(), (-state.scrollY).toFloat())
    }

    private fun commitStrokes(strokes: Map<InProgressStrokeId, Stroke>) {
        val added = ArrayList<Element>()
        for ((_, stroke) in strokes) toFreedraw(stroke)?.let(added::add)
        if (added.isNotEmpty()) state.commit(state.scene.elements + added)
        // Swap the wet ink for the saved stroke in the same frame. Waiting a frame left Ink's own
        // rendering of the finished stroke on screen for an instant, which could show a stray line.
        layer.invalidate()
        ink.removeFinishedStrokes(strokes.keys)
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
            if (input.hasPressure) { hasPressure = true; pressures.add(curve(input.pressure).coerceIn(0.05f, 1f)) } else pressures.add(0.5f)
        }
        val s = state.currentPenStyle
        if (state.penKind == PenKind.Pencil) {
            // An even pressure all along is an even width, here and in Obsidian
            hasPressure = true
            pressures.fill(0.5f)
        }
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

    /** Draw a loop around strokes to erase them all at once. */
    private inner class EraserLassoGesture : ToolGesture() {
        private val path = ArrayList<Vec>()

        override fun down(ev: MotionEvent) { path.clear(); path.add(scenePoint(ev)) }

        override fun move(ev: MotionEvent) {
            for (h in 0 until ev.historySize) path.add(state.toScene(ev.getHistoricalX(h), ev.getHistoricalY(h)))
            path.add(scenePoint(ev))
            erasing.clear()
            if (path.size > 3) for (e in state.scene.elements) {
                if (!e.isDeleted && !e.locked && e.containerId == null && insideLasso(e, path)) erasing.add(e.id)
            }
            layer.invalidate()
        }

        override fun up(ev: MotionEvent) {
            if (erasing.isNotEmpty()) { state.delete(erasing.toSet()); tick() }
            erasing.clear(); path.clear()
        }

        override fun cancel(ev: MotionEvent) { erasing.clear(); path.clear() }

        override fun draw(canvas: Canvas) {
            if (path.size < 2) return
            val p = Path()
            p.moveTo(state.toScreenX(path[0].x), state.toScreenY(path[0].y))
            for (pt in path.drop(1)) p.lineTo(state.toScreenX(pt.x), state.toScreenY(pt.y))
            overlayPaint.apply { style = Paint.Style.FILL; color = 0x18E03131; pathEffect = null }
            canvas.drawPath(p, overlayPaint)
            overlayPaint.apply { style = Paint.Style.STROKE; color = 0xCCE03131.toInt(); strokeWidth = 1.5f * density; pathEffect = DashPathEffect(floatArrayOf(6 * density, 5 * density), 0f) }
            canvas.drawPath(p, overlayPaint)
        }
    }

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
            val tiny = e.width * state.zoom < 8 && e.height * state.zoom < 8
            val under = if (tiny) topElementAt(start)?.takeIf { it.id != e.id } else null
            if (under != null) {
                state.setElements(state.scene.elements.filter { it.id != e.id })
                state.end()
                fingerSelect(under)
                return
            }
            if (tiny) {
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
            val updated = if (e.elbowed) {
                EditorState.withAbsolutePoints(e, state.elbowRoute(s, end, startTarget, endTarget))
            } else {
                endTarget?.let { end = state.snapToOutline(it, startTarget?.center() ?: s) }
                startTarget?.let { s = state.snapToOutline(it, if (endTarget != null) endTarget!!.center() else end) }
                EditorState.withAbsolutePoints(e, listOf(s, end))
            }
            element = updated
            state.setElements(state.scene.elements.map { if (it.id == e.id) updated else it })
        }

        override fun up(ev: MotionEvent) {
            val e = element ?: return
            if (hypot(e.width, e.height) * state.zoom < 10) {
                state.setElements(state.scene.elements.filter { it.id != e.id })
                state.end()
                // A tap on something selects it; a second tap writes in it
                topElementAt(start)?.let(::fingerSelect)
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
            hit != null && (hit.type in ElementType.shapes || hit.isLinear) -> writeIn(hit)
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

    /** Opens the text of a shape or arrow (its label), creating it if there is none. */
    fun writeIn(target: Element) {
        val bound = target.boundElements.orEmpty().firstOrNull { it.type == "text" }?.let { b -> state.scene.byId(b.id) }
        if (bound != null && !bound.isDeleted) { onEditText(bound); return }
        newTextIn(target)?.let(onEditText)
    }

    /** "Text" in the selection bar: write in the selected shape or arrow. */
    fun writeInSelection() {
        val target = state.selectedElements.singleOrNull()?.takeIf { it.type in ElementType.shapes || it.isLinear } ?: return
        writeIn(target)
    }

    private fun newTextIn(target: Element): Element? {
        if (target.type !in ElementType.shapes && !target.isLinear) return null
        val s = state.style
        val at = if (target.isLinear) EditorState.labelAnchor(target) else target.center()
        return Element(
            id = Element.newId(), type = ElementType.TEXT, x = at.x, y = at.y,
            strokeColor = if (target.isLinear) target.strokeColor else s.strokeColor, opacity = s.opacity, fontFamily = s.fontFamily,
            fontSize = if (target.isLinear) min(s.fontSize, 16.0) else s.fontSize,
            textAlign = "center", verticalAlign = "middle", containerId = target.id, roughness = 0.0, strokeWidth = 2.0,
        )
    }

    // ---- quick create: the next shape of a flowchart, joined by an arrow ----

    private enum class Side(val dx: Int, val dy: Int) { Right(1, 0), Bottom(0, 1), Left(-1, 0), Top(0, -1) }

    private fun quickSource(): Element? {
        val e = state.selectedElements.singleOrNull() ?: return null
        if (e.type !in ElementType.shapes || e.angle != 0.0 || e.locked || state.tool == Tool.Eraser) return null
        return e
    }

    private fun quickButton(e: Element, side: Side): Vec {
        val off = 30 * density / state.scale
        return Vec(e.center().x + side.dx * (e.width / 2 + off), e.center().y + side.dy * (e.height / 2 + off))
    }

    private fun quickCreateAt(p: Vec): Side? {
        val e = quickSource() ?: return null
        val r = 16 * density / state.scale
        return Side.entries.firstOrNull { dist(quickButton(e, it), p) < r }
    }

    private inner class QuickCreateGesture(private val side: Side) : ToolGesture() {
        private var downAt = Vec(0.0, 0.0)
        override fun down(ev: MotionEvent) { downAt = Vec(ev.x.toDouble(), ev.y.toDouble()) }
        override fun move(ev: MotionEvent) {}
        override fun up(ev: MotionEvent) {
            if (hypot(ev.x - downAt.x, ev.y - downAt.y) > 24 * density) return
            val src = quickSource() ?: return
            val gap = 90.0
            val nx = src.x + side.dx * (src.width + gap)
            val ny = src.y + side.dy * (src.height + gap)
            val copy = src.copy(id = Element.newId(), x = nx, y = ny, boundElements = null, seed = Element.newSeed(), version = 1, groupIds = emptyList())
            val from = src.center()
            val to = copy.center()
            val s = state.snapToOutline(src, to)
            val t = state.snapToOutline(copy, from)
            val arrowStyle = state.style.copy(strokeColor = src.strokeColor)
            var arrow = arrowStyle.applyTo(Element(id = Element.newId(), type = ElementType.ARROW, x = s.x, y = s.y, points = listOf(Vec(0.0, 0.0), Vec(0.0, 0.0))))
            if (arrow.endArrowhead == null) arrow = arrow.copy(endArrowhead = "arrow")
            arrow = EditorState.withAbsolutePoints(arrow, listOf(s, t))
            var elements = state.scene.elements + copy + arrow
            elements = state.bind(elements, arrow.id, src.id, copy.id)
            state.commit(elements, setOf(copy.id))
            tick()
            layer.invalidate()
        }
    }

    // ---- select: tap, move, lasso, resize, rotate, edit points ----

    private sealed interface Handle
    private data class Corner(val index: Int) : Handle
    private data object Rotation : Handle
    private data class PointHandle(val index: Int) : Handle
    /** The middle of a segment of a line or arrow: dragging it adds a point there. */
    private data class MidHandle(val segment: Int) : Handle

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
            if (!e.elbowed) midpoints(e).forEachIndexed { i, m -> if (dist(m, p) < handleRadius * 1.2) return MidHandle(i) }
            return null
        }
        val f = selectionFrame() ?: return null
        if (state.selectedElements.any { it.locked }) return null
        if (dist(f.rotationHandle(28 * density / state.scale), p) < handleRadius * 1.4) return Rotation
        f.corners().forEachIndexed { i, c -> if (dist(c, p) < handleRadius * 1.4) return Corner(i) }
        return null
    }

    /** Middles of each segment of a line or arrow, where a new point can be pulled out (only when long enough). */
    private fun midpoints(e: Element): List<Vec> {
        val pts = e.points.map { rotate(Vec(e.x + it.x, e.y + it.y), e.center(), e.angle) }
        return (1 until pts.size).map { i -> Vec((pts[i - 1].x + pts[i].x) / 2, (pts[i - 1].y + pts[i].y) / 2) }
            .mapIndexed { i, m -> if (dist(pts[i], pts[i + 1]) * state.zoom > 60) m else Vec(Double.NaN, Double.NaN) }
    }

    private fun topElementAt(p: Vec, tolerance: Double = 10.0 / state.zoom): Element? {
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

    private inner class SelectGesture(private val forceLasso: Boolean, private val finger: Boolean = false) : ToolGesture() {
        private val brush = !forceLasso && !finger && state.selectMode == SelectMode.Brush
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
                h is MidHandle -> {
                    // Pull a new point out of the segment's middle, then drag it like any point
                    val e = state.selectedElements.single()
                    val abs = e.points.map { Vec(e.x + it.x, e.y + it.y) }.toMutableList()
                    abs.add(h.segment + 1, rotate(start, e.center(), -e.angle))
                    state.begin()
                    state.setElements(state.scene.elements.map { if (it.id == e.id) EditorState.withAbsolutePoints(e, abs) else it })
                    origin = state.scene.elements
                    handle = PointHandle(h.segment + 1)
                    kind = 5
                }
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
                    } else if (brush) {
                        kind = 6
                        state.selection = emptySet()
                        lasso = arrayListOf(start)
                        brushAt(start)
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
                    guides = emptyList()
                    if (state.snapToGrid) {
                        // The selection's corner lands on the grid
                        origin.filter { it.id in state.selection }.map { rotatedBounds(it) }.reduceOrNull { a, b -> a.union(b) }?.let { b ->
                            dx = snap(b.minX + dx, GRID) - b.minX
                            dy = snap(b.minY + dy, GRID) - b.minY
                        }
                    } else {
                        val snapped = smartGuides(dx, dy)
                        dx = snapped.first; dy = snapped.second
                    }
                    state.moveFrom(origin, state.selection, dx, dy)
                }
                2 -> {
                    for (h in 0 until ev.historySize) lasso?.add(state.toScene(ev.getHistoricalX(h), ev.getHistoricalY(h)))
                    lasso?.add(p)
                }
                6 -> {
                    for (h in 0 until ev.historySize) state.toScene(ev.getHistoricalX(h), ev.getHistoricalY(h)).let { lasso?.add(it); brushAt(it) }
                    lasso?.add(p)
                    brushAt(p)
                }
                3 -> resize(p)
                4 -> rotateTo(p)
                5 -> movePoint(p)
            }
            layer.invalidate()
        }

        /** Guide lines shown while moving (scene coordinates: x1, y1, x2, y2). */
        private var guides: List<DoubleArray> = emptyList()
        private var guideTargets: List<Bounds>? = null

        /**
         * Smart guides: when an edge or the center of what moves comes close to one of another
         * element's, it snaps there and a line shows the alignment.
         */
        private fun smartGuides(dx0: Double, dy0: Double): Pair<Double, Double> {
            val moving = origin.filter { it.id in state.selection }.map { rotatedBounds(it) }.reduceOrNull { a, b -> a.union(b) } ?: return dx0 to dy0
            val ids = state.selection + state.scene.elements.filter { it.containerId in state.selection }.map { it.id }
            val view = Bounds(-state.scrollX, -state.scrollY, width / state.scale - state.scrollX, height / state.scale - state.scrollY)
            val targets = guideTargets ?: origin.filter { !it.isDeleted && it.id !in ids && it.containerId == null && !(it.isLinear && it.startBinding != null) }
                .map { rotatedBounds(it) }.filter { it.intersects(view) }.take(300).also { guideTargets = it }
            val threshold = 6.0 / state.zoom
            val b = Bounds(moving.minX + dx0, moving.minY + dy0, moving.maxX + dx0, moving.maxY + dy0)
            fun best(mine: List<Double>, theirs: (Bounds) -> List<Double>): Pair<Double, Double>? {
                var bestD = threshold
                var result: Pair<Double, Double>? = null
                for (t in targets) for (v in theirs(t)) for (m in mine) {
                    val d = kotlin.math.abs(v - m)
                    if (d < bestD) { bestD = d; result = (v - m) to v }
                }
                return result
            }
            val sx = best(listOf(b.minX, b.center.x, b.maxX)) { listOf(it.minX, it.center.x, it.maxX) }
            val sy = best(listOf(b.minY, b.center.y, b.maxY)) { listOf(it.minY, it.center.y, it.maxY) }
            val dx = dx0 + (sx?.first ?: 0.0)
            val dy = dy0 + (sy?.first ?: 0.0)
            val nb = Bounds(moving.minX + dx, moving.minY + dy, moving.maxX + dx, moving.maxY + dy)
            val lines = ArrayList<DoubleArray>()
            sx?.let { (_, x) ->
                val related = targets.filter { t -> listOf(t.minX, t.center.x, t.maxX).any { kotlin.math.abs(it - x) < 0.5 } }
                val top = (related.map { it.minY } + nb.minY).min(); val bottom = (related.map { it.maxY } + nb.maxY).max()
                lines.add(doubleArrayOf(x, top, x, bottom))
            }
            sy?.let { (_, y) ->
                val related = targets.filter { t -> listOf(t.minY, t.center.y, t.maxY).any { kotlin.math.abs(it - y) < 0.5 } }
                val left = (related.map { it.minX } + nb.minX).min(); val right = (related.map { it.maxX } + nb.maxX).max()
                lines.add(doubleArrayOf(left, y, right, y))
            }
            guides = lines
            return dx to dy
        }

        /** Brush selection: whatever the pen passes over joins the selection. */
        private fun brushAt(p: Vec) {
            val hit = topElementAt(p, 14.0 / state.zoom) ?: return
            if (hit.locked || hit.id in state.selection) return
            state.selection = state.selection + withGroup(hit)
            tick()
        }

        private fun resize(raw: Vec) {
            val f = frame ?: return
            // With the magnet on, the dragged corner lands on the grid (unrotated frames)
            val p = if (state.snapToGrid && f.angle == 0.0) snapPoint(raw) else raw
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
            if (state.snapToGrid || abs(snapped - target) < Math.toRadians(4.0)) delta = snapped - f.angle
            state.rotateFrom(origin, state.selection, c, delta)
        }

        private fun movePoint(p: Vec) {
            val e = origin.firstOrNull { it.id in state.selection } ?: return
            val index = (handle as PointHandle).index
            val local = rotate(snapPoint(p), e.center(), -e.angle)
            val abs = e.points.map { Vec(e.x + it.x, e.y + it.y) }.toMutableList()
            abs[index] = local
            if (e.elbowed) {
                if (index != 0 && index != abs.lastIndex) return
                val target = state.bindableAt(p, exclude = e.id)
                pointTarget = target
                val byId = state.scene.elements.associateBy { it.id }
                val st = if (index == 0) target else e.startBinding?.elementId?.let { byId[it] }
                val et = if (index == abs.lastIndex) target else e.endBinding?.elementId?.let { byId[it] }
                var routed = EditorState.withAbsolutePoints(e, state.elbowRoute(abs.first(), abs.last(), st, et))
                routed = routed.copy(
                    startBinding = if (index == 0) null else routed.startBinding,
                    endBinding = if (index == abs.lastIndex) null else routed.endBinding,
                )
                var elements = state.scene.elements.map { if (it.id == e.id) routed else it }
                elements = state.bind(elements, e.id, st?.id, et?.id)
                state.setElements(elements)
                return
            }
            var updated = EditorState.withAbsolutePoints(e, abs)
            val isEnd = index == 0 || index == abs.lastIndex
            var elements = state.scene.elements.map { if (it.id == e.id) updated else it }
            if (isEnd && e.angle == 0.0) {
                val target = state.bindableAt(p, exclude = e.id)
                pointTarget = target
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
                        val touch = state.selectMode == SelectMode.Touch && !forceLasso
                        val inside = state.scene.elements.filter {
                            !it.isDeleted && it.containerId == null && !it.locked &&
                                if (touch) touchesLasso(it, path, 4.0 / state.zoom) else insideLasso(it, path)
                        }
                        state.selection = inside.flatMap { withGroup(it) }.toSet()
                        if (inside.isNotEmpty()) tick()
                    }
                }
                6 -> {
                    lasso = null
                    if (state.selection.isNotEmpty()) tick()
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
                else if (hit.type in ElementType.shapes || hit.isLinear) writeIn(hit)
                lastTapId = null
            } else {
                lastTapId = hit.id
                lastTap = now
                state.selection = withGroup(hit)
            }
        }

        private var pointTarget: Element? = null

        override fun cancel(ev: MotionEvent) {
            lasso = null
            if (kind != 2 && kind != 6) { state.setElements(origin); state.end() }
        }

        override fun draw(canvas: Canvas) {
            if (kind == 5) pointTarget?.let { drawOutline(canvas, it, accentColor, 2.5f) }
            if (kind == 1 && moved) for (g in guides) {
                overlayPaint.apply { style = Paint.Style.STROKE; color = 0xFFE03131.toInt(); strokeWidth = 1f * density; pathEffect = DashPathEffect(floatArrayOf(4 * density, 4 * density), 0f) }
                canvas.drawLine(state.toScreenX(g[0]), state.toScreenY(g[1]), state.toScreenX(g[2]), state.toScreenY(g[3]), overlayPaint)
            }
            val path = lasso ?: return
            if (path.size < 2) return
            val p = Path()
            p.moveTo(state.toScreenX(path[0].x), state.toScreenY(path[0].y))
            for (pt in path.drop(1)) p.lineTo(state.toScreenX(pt.x), state.toScreenY(pt.y))
            if (kind == 6) {
                overlayPaint.apply {
                    style = Paint.Style.STROKE; color = (accentColor and 0xFFFFFF) or 0x40000000; strokeWidth = 28f * density
                    strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; pathEffect = null
                }
                canvas.drawPath(p, overlayPaint)
                return
            }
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

    private val sceneCache = SceneCache()

    /**
     * For big drawings: everything that is not changing is drawn once into a bitmap, which then
     * just slides and scales while the canvas moves. What a gesture is changing is drawn live on
     * top until the gesture ends, then the bitmap is redrawn with it.
     */
    private inner class SceneCache {
        private var bitmap: android.graphics.Bitmap? = null
        private var scale = 0.0
        private var originX = 0.0
        private var originY = 0.0
        private var instances: Map<String, Element> = emptyMap()
        private var live: Set<String> = emptySet()
        private var labelBg = 0
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        fun draw(canvas: Canvas, scene: dev.martinvergara.pizarra.scene.Scene, skip: Set<String>, dimmed: Set<String>): Boolean {
            val elements = scene.elements
            if (elements.size < CACHE_MIN_ELEMENTS || width == 0 || height == 0) { release(); return false }
            val changed = HashSet<String>()
            for (e in elements) if (instances[e.id] !== e) changed.add(e.id)
            if (instances.size != elements.size - changed.count { it !in instances }) {
                val now = elements.mapTo(HashSet()) { it.id }
                for (id in instances.keys) if (id !in now) changed.add(id)
            }
            val forced = skip + dimmed
            val wantLive = if (gesture != null) live + changed + forced else forced
            val pinching = mode == Mode.Navigate && navCount > 1
            val scaleOk = state.scale == scale || (pinching && scale > 0 && state.scale / scale in 0.5..2.0)
            val b = bitmap
            val m = CACHE_MARGIN * density
            val covered = b != null && run {
                val left = -state.scrollX; val top = -state.scrollY
                val right = width / state.scale - state.scrollX; val bottom = height / state.scale - state.scrollY
                left >= originX && top >= originY && right <= originX + b.width / scale && bottom <= originY + b.height / scale
            }
            val valid = b != null && covered && scaleOk && labelBg == renderer.labelBackground && wantLive == live && live.containsAll(changed)
            if (!valid) rebuild(scene, wantLive, m)
            val bmp = bitmap ?: return false
            canvas.save()
            canvas.translate(((originX + state.scrollX) * state.scale).toFloat(), ((originY + state.scrollY) * state.scale).toFloat())
            val k = (state.scale / scale).toFloat()
            if (k != 1f) canvas.scale(k, k)
            canvas.drawBitmap(bmp, 0f, 0f, paint)
            canvas.restore()
            if (live.isNotEmpty()) {
                canvas.save()
                canvas.scale(state.scale.toFloat(), state.scale.toFloat())
                canvas.translate(state.scrollX.toFloat(), state.scrollY.toFloat())
                val byId = if (elements.any { it.containerId != null }) elements.associateBy { it.id } else emptyMap()
                for (e in elements) {
                    if (e.isDeleted || e.id !in live || e.id in skip) continue
                    renderer.drawElement(canvas, e, if (e.id in dimmed) 0.3f else 1f, e.containerId?.let { byId[it] })
                }
                canvas.restore()
            }
            return true
        }

        private fun rebuild(scene: dev.martinvergara.pizarra.scene.Scene, wantLive: Set<String>, margin: Float) {
            val w = (width + 2 * margin).toInt()
            val h = (height + 2 * margin).toInt()
            val bmp = bitmap?.takeIf { it.width == w && it.height == h }
                ?: android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).also { bitmap?.recycle(); bitmap = it }
            bmp.eraseColor(0)
            scale = state.scale
            originX = -state.scrollX - margin / scale
            originY = -state.scrollY - margin / scale
            val c = Canvas(bmp)
            c.scale(scale.toFloat(), scale.toFloat())
            c.translate((-originX).toFloat(), (-originY).toFloat())
            val area = RectF(originX.toFloat(), originY.toFloat(), (originX + w / scale).toFloat(), (originY + h / scale).toFloat())
            renderer.draw(c, scene, area, skip = wantLive)
            instances = scene.elements.associateBy { it.id }
            live = wantLive
            labelBg = renderer.labelBackground
        }

        fun release() {
            if (bitmap == null) return
            bitmap?.recycle()
            bitmap = null
            instances = emptyMap()
            live = emptySet()
            scale = 0.0
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        sceneCache.release()
    }

    private inner class SceneLayer(context: Context) : View(context) {
        override fun onDraw(canvas: Canvas) {
            val bg = renderer.background(state.scene)
            canvas.drawColor(bg)
            renderer.labelBackground = bg
            if (pattern != Pattern.Plain) drawPattern(canvas, bg)

            val scene = state.scene
            val editing = state.editingText
            val skip = setOfNotNull(editing?.id)
            val cached = sceneCache.draw(canvas, scene, skip, erasing)
            canvas.save()
            canvas.scale(state.scale.toFloat(), state.scale.toFloat())
            canvas.translate(state.scrollX.toFloat(), state.scrollY.toFloat())
            if (!cached) {
                val visible = RectF((-state.scrollX).toFloat(), (-state.scrollY).toFloat(), (width / state.scale - state.scrollX).toFloat(), (height / state.scale - state.scrollY).toFloat())
                renderer.draw(canvas, scene, visible, skip = skip, dimmed = erasing)
            }
            if (editing != null && editing.text.isNotEmpty()) renderer.drawElement(canvas, editing, 1f, editing.containerId?.let { scene.byId(it) })
            canvas.restore()

            drawLinkBadges(canvas)
            drawSelection(canvas)
            gesture?.draw(canvas)
            drawHover(canvas)
            latency?.summary?.let { text ->
                overlayPaint.apply { style = Paint.Style.FILL; color = 0xCC888888.toInt(); textSize = 12 * density; pathEffect = null }
                canvas.drawText(text, 16 * density, rootWindowInsets?.systemWindowInsetTop?.plus(20 * density) ?: (48 * density), overlayPaint)
            }
            renderer.trim(scene)
        }

        private fun drawPattern(canvas: Canvas, bg: Int) {
            // The same step the magnet uses, so what you see is where things land
            var step = GRID * state.scale
            while (step < 12 * density) step *= 5
            val dots = pattern == Pattern.Dots
            gridPaint.color = when {
                bg == paper.sheet -> if (dots) paper.dot else paper.line
                // A drawing with its own background color
                Contrast.luminance(bg) < 0.2 -> if (dots) 0x40FFFFFF else 0x26FFFFFF
                else -> if (dots) 0x40000000 else 0x1F000000
            }
            val r = (1.2f * density).coerceAtMost((step / 8).toFloat())
            val ox = ((state.scrollX * state.scale) % step + step) % step
            val oy = ((state.scrollY * state.scale) % step + step) % step
            if (!dots) {
                gridPaint.strokeWidth = density
                var line = oy
                while (line < height) { canvas.drawLine(0f, line.toFloat(), width.toFloat(), line.toFloat(), gridPaint); line += step }
                if (pattern == Pattern.Grid) {
                    line = ox
                    while (line < width) { canvas.drawLine(line.toFloat(), 0f, line.toFloat(), height.toFloat(), gridPaint); line += step }
                }
                return
            }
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
                // Faint dots in each segment's middle: pull one to bend the line there
                if (!linear.elbowed) for (m in midpoints(linear)) {
                    if (m.x.isNaN()) continue
                    handlePaint.style = Paint.Style.FILL; handlePaint.color = (accentColor and 0xFFFFFF) or 0x66000000
                    canvas.drawCircle(state.toScreenX(m.x), state.toScreenY(m.y), hr * 0.7f, handlePaint)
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
            quickSource()?.let { src ->
                // Small arrows on each side: tap one to add the next shape there, already joined
                for (side in Side.entries) {
                    val b = quickButton(src, side)
                    val x = state.toScreenX(b.x); val y = state.toScreenY(b.y)
                    overlayPaint.apply { style = Paint.Style.FILL; color = (accentColor and 0xFFFFFF) or 0x26000000; pathEffect = null }
                    canvas.drawCircle(x, y, 11 * density, overlayPaint)
                    overlayPaint.apply { style = Paint.Style.STROKE; color = accentColor; strokeWidth = 2f * density; strokeCap = Paint.Cap.ROUND }
                    val l = 5 * density
                    val ax = side.dx * l; val ay = side.dy * l
                    canvas.drawLine(x - ax, y - ay, x + ax, y + ay, overlayPaint)
                    canvas.drawLine(x + ax, y + ay, x + ax * 0.2f - ay * 0.8f, y + ay * 0.2f + ax * 0.8f, overlayPaint)
                    canvas.drawLine(x + ax, y + ay, x + ax * 0.2f + ay * 0.8f, y + ay * 0.2f - ax * 0.8f, overlayPaint)
                }
            }
        }

        private fun drawHover(canvas: Canvas) {
            val p = hoverPoint ?: return
            if (SystemClock.uptimeMillis() - lastHover > 1500) return
            val x = state.toScreenX(p.x)
            val y = state.toScreenY(p.y)
            overlayPaint.pathEffect = null
            when (state.tool) {
                Tool.Pen -> {
                    val s = state.currentPenStyle
                    // As wide and as strong as the stroke will be
                    val r = max(1.5 * density, s.strokeWidth * 4.25 * penWidthFactor() / 2 * state.scale).toFloat()
                    val alpha = (renderer.penOpacity(s.opacity).coerceIn(0.0, 1.0) * 255).roundToInt()
                    overlayPaint.apply { style = Paint.Style.FILL; color = (renderer.penColor(s.strokeColor, s.opacity) and 0xFFFFFF) or (alpha shl 24) }
                    canvas.drawCircle(x, y, r, overlayPaint)
                    // A pale ink still shows where it is
                    overlayPaint.apply { style = Paint.Style.STROKE; color = 0x66888888; strokeWidth = density }
                    canvas.drawCircle(x, y, r + density, overlayPaint)
                }
                Tool.Eraser -> {
                    overlayPaint.apply { style = Paint.Style.STROKE; color = 0x99888888.toInt(); strokeWidth = 1.5f * density }
                    // The same size the eraser really erases (8 dp around the tip)
                    if (state.eraserLasso) canvas.drawCircle(x, y, 3 * density, overlayPaint) else canvas.drawCircle(x, y, 8 * density, overlayPaint)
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

        /** Drawings with at least this many elements use the bitmap cache. */
        const val CACHE_MIN_ELEMENTS = 150

        /** Extra drawn around the screen (dp), so short pans need no redraw. */
        const val CACHE_MARGIN = 160f
        const val HOLD_MS = 550L
    }
}
