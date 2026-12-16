package io.github.devileyes.opticaldemo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.Button
import io.github.devileyes.opticaldemo.game.Element
import io.github.devileyes.opticaldemo.game.FormulaPreview
import io.github.devileyes.opticaldemo.game.VisitRings
import io.github.devileyes.opticaldemo.game.ScreenVisitGate
import io.github.devileyes.opticaldemo.game.CollectionTouch
import io.github.devileyes.opticaldemo.game.VirtualCenterTap
import io.github.devileyes.opticaldemo.game.Principle
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.min
import kotlin.math.hypot
import kotlin.math.ceil

/** Pure screen-space drawing. No access to camera pixels or hardware. */
class SealHud(context: Context, private val draft: FormulaPreview,
              private val onPrinciple: (Principle) -> Unit,
              private val onElement: (Element) -> Boolean) : ViewGroup(context) {
    private val gold = Color.rgb(204, 175, 111)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val powers = listOf(Principle.DEATH, Principle.LIGHT, Principle.DARKNESS, Principle.LIFE)
    private val labels = listOf("Смерть", "Свет", "Тьма", "Жизнь")
    private val elements = Element.values()
    private val colors = listOf(0xfff4f3ed.toInt(), 0xff4598ed.toInt(),
        0xfff04438.toInt(), 0xffb07a4d.toInt(), 0xfff1d34e.toInt())
    private val paths = mutableListOf<Pair<Int, Path>>()
    private var side = 0f
    private var leftEdge = 0f
    private var topEdge = 0f
    private var pointer = -1
    private val visitGate = ScreenVisitGate()
    private var last: PointF? = null
    private var lastMid: PointF? = null
    private var ink: Path? = null
    private var inkColor = gold
    var resultColor: Int? = null
    var onPrincipleVisualChanged: (() -> Unit)? = null
    var onCenterTap: (() -> Boolean)? = null
    var canCenterTap: (() -> Boolean)? = null
    var onConfirmTap: (() -> Boolean)? = null
    var canConfirmTap: (() -> Boolean)? = null
    private val centerTouch = VirtualCenterTap()
    private var centerStartX = 0f
    private var centerStartY = 0f
    private fun inCenter(x: Float, y: Float): Boolean = side > 0f &&
        hypot((x - width / 2f).toDouble(), (y - height / 2f).toDouble()) <= side * VirtualCenterTap.COLLECTION_RADIUS
    private fun inConfirmationCenter(x: Float, y: Float): Boolean = side > 0f &&
        hypot((x - width / 2f).toDouble(), (y - height / 2f).toDouble()) <= side * VirtualCenterTap.CONFIRM_RADIUS

    init {
        setWillNotDraw(false)
        isClickable = true
        powers.forEachIndexed { i, power ->
            addView(Button(context).apply {
                text = labels[i]
                contentDescription = labels[i]
                textSize = 10f
                isAllCaps = false
                minWidth = 0
                minHeight = 0
                setPadding(0, 0, 0, 0)
                setBackgroundColor(Color.TRANSPARENT)
                // Accepted events are acknowledged centrally by the game's
                // standard UI feedback path. No second default button pulse.
                isHapticFeedbackEnabled = false
                setTextColor(Color.TRANSPARENT)
                setShadowLayer(2f, 0f, 1f, Color.BLACK)
                setOnClickListener {
                    if (ScreenVisitGate.isNewPrinciple(draft.principle, power)) onPrinciple(power)
                }
            })
        }
    }

    private fun dp(value: Int): Float = resources.displayMetrics.density * value
    // Bounds in the same 904x885 cropped artwork used by ornamentalHud (09).
    // Top-left, top-right, bottom-left, bottom-right medallions.
    private val medallionBounds = listOf(
        intArrayOf(19, 44, 259, 294),
        intArrayOf(645, 44, 885, 294),
        intArrayOf(19, 580, 259, 848),
        intArrayOf(645, 580, 885, 848)
    )
    private fun artScale(w: Int, h: Int): Float = min(w / 904f, h / 885f)
    private fun glyphRadius(): Float = min(dp(20), side * .06f)
    private fun node(i: Int): PointF {
        val angle = -Math.PI / 2 + i * 2 * Math.PI / 5
        val radius = side * .29f
        return PointF(leftEdge + side / 2 + radius * cos(angle).toFloat(),
            topEdge + side / 2 + radius * sin(angle).toFloat())
    }
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val scale = artScale(w, h)
        for (i in 0 until childCount) {
            val b = medallionBounds[i]
            getChildAt(i).measure(
                MeasureSpec.makeMeasureSpec(((b[2] - b[0]) * scale).toInt(), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(((b[3] - b[1]) * scale).toInt(), MeasureSpec.EXACTLY))
        }
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        side = min(width, height).toFloat()
        leftEdge = (width - side) / 2
        topEdge = (height - side) / 2
        val scale = artScale(width, height)
        val artLeft = (width - 904f * scale) / 2f
        val artTop = (height - 885f * scale) / 2f
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val b = medallionBounds[i]
            val x = (artLeft + b[0] * scale).toInt()
            val y = (artTop + b[1] * scale).toInt()
            child.layout(x, y, x + child.measuredWidth, y + child.measuredHeight)
        }
        onPrincipleVisualChanged?.invoke()
    }
    // Same bounds as the existing medallions; the overlay never changes touch geometry.
    fun selectedMedallionBounds(): RectF? {
        val index = powers.indexOf(draft.principle)
        if (index < 0) return null
        return medallionBoundsAt(index)
    }
    /** Artwork follows the existing button layout; it never redefines hit regions. */
    fun medallionBoundsAt(index: Int): RectF? {
        if (index !in 0 until childCount) return null
        val child = getChildAt(index)
        if (child.width <= 0 || child.height <= 0) return null
        return RectF(child.left.toFloat(), child.top.toFloat(), child.right.toFloat(), child.bottom.toFloat())
    }
    fun refresh() {
        powers.forEachIndexed { i, power ->
            val child = getChildAt(i)
            val chosen = draft.principle == power
            child.isSelected = chosen
            child.background = null
        }
        onPrincipleVisualChanged?.invoke()
        invalidate()
    }
    fun clearTrace() {
        paths.clear()
        visitGate.resetAttempt()
        endStroke()
        resultColor = null
        invalidate()
    }
    fun endStroke() {
        centerTouch.clear()
        pointer = -1
        visitGate.endStroke()
        last = null
        lastMid = null
        ink = null
    }
    private fun sample(x: Float, y: Float) {
        if (!draft.active || side <= 0f) return
        val point = PointF(x, y)
        val hit = elements.firstOrNull {
            val n = node(it.ordinal)
            hypot((x - n.x).toDouble(), (y - n.y).toDouble()) <= glyphRadius() + dp(5)
        }
        val prev = last
        val mayStartSecond = draft.figures.size == 1 && draft.current.isEmpty()
        if (visitGate.sample(hit, mayStartSecond, onElement) && hit != null) {
            // Only a committed screen visit changes the visual ink.
            inkColor = colors[hit.ordinal]
            ink = null
            lastMid = null
        }
        if (ink == null) {
            if (paths.size >= 512) paths.removeAt(0)
            ink = Path().apply { moveTo(prev?.x ?: x, prev?.y ?: y) }
            paths.add(inkColor to ink!!)
        }
        if (prev != null) {
            val mid = PointF((prev.x + x) / 2, (prev.y + y) / 2)
            ink?.quadTo(prev.x, prev.y, mid.x, mid.y)
            lastMid = mid
        }
        last = point
    }
    private fun moveToSample(x: Float, y: Float) {
        val prev = last
        if (prev == null) { sample(x, y); return }
        // Interpolate missed screen touch samples, not camera data.
        val distance = hypot((x - prev.x).toDouble(), (y - prev.y).toDouble())
        val steps = ceil(distance / dp(8)).toInt().coerceIn(1, 128)
        for (i in 1..steps) {
            val f = i.toFloat() / steps
            sample(prev.x + (x - prev.x) * f, prev.y + (y - prev.y) * f)
        }
    }
    private fun routeSample(x: Float, y: Float) {
        val wasTap = centerTouch.route == CollectionTouch.Route.TAP
        val moved = wasTap &&
            (hypot((x - centerStartX).toDouble(), (y - centerStartY).toDouble()) >
                android.view.ViewConfiguration.get(context).scaledTouchSlop ||
                (centerTouch.pending == VirtualCenterTap.Action.CONFIRM && !inConfirmationCenter(x, y)))
        if (centerTouch.move(moved, draft.active) == CollectionTouch.Route.DRAW) {
            // A center-start drag is still a normal formula stroke, never a confirmation.
            if (wasTap) sample(centerStartX, centerStartY)
            moveToSample(x, y)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val route = centerTouch.begin(
                    confirmEligible = canConfirmTap?.invoke() == true && inConfirmationCenter(event.x, event.y),
                    collectionEligible = canCenterTap?.invoke() == true && inCenter(event.x, event.y),
                    drawingActive = draft.active)
                if (route == CollectionTouch.Route.IGNORE) return false
                pointer = event.getPointerId(0)
                parent?.requestDisallowInterceptTouchEvent(true)
                if (route == CollectionTouch.Route.TAP) {
                    centerStartX = event.x
                    centerStartY = event.y
                } else sample(event.x, event.y)
            }
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(pointer)
                if (index >= 0) {
                    for (i in 0 until event.historySize)
                        routeSample(event.getHistoricalX(index, i), event.getHistoricalY(index, i))
                    routeSample(event.getX(index), event.getY(index))
                }
            }
            MotionEvent.ACTION_UP -> {
                if (pointer >= 0) {
                    routeSample(event.x, event.y)
                    if (centerTouch.route == CollectionTouch.Route.TAP) {
                        val action = centerTouch.take(
                            confirmEligible = inConfirmationCenter(event.x, event.y) && canConfirmTap?.invoke() == true,
                            collectionEligible = inCenter(event.x, event.y) && canCenterTap?.invoke() == true)
                        val accepted = when (action) {
                            VirtualCenterTap.Action.CONFIRM -> onConfirmTap?.invoke() == true
                            VirtualCenterTap.Action.COLLECT -> onCenterTap?.invoke() == true
                            null -> false
                        }
                        if (accepted) performClick()
                    } else if (centerTouch.route == CollectionTouch.Route.DRAW) {
                        last?.let { ink?.lineTo(it.x, it.y) }
                        performClick()
                    }
                }
                endStroke()
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (centerTouch.route == CollectionTouch.Route.TAP) endStroke()
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.getPointerId(event.actionIndex) == pointer) endStroke()
            }
            MotionEvent.ACTION_CANCEL -> endStroke()
        }
        invalidate()
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (side <= 0f) return
        val cx = leftEdge + side / 2
        val cy = topEdge + side / 2
        paint.style = Paint.Style.STROKE
        paint.color = Color.argb(100, 204, 175, 111)
        paint.strokeWidth = dp(1)
        // Minimal decorative rings, independent of all touch geometry.
        canvas.drawCircle(cx, cy, side * .29f, paint)
        canvas.drawCircle(cx, cy, side * .35f, paint)
        paint.color = Color.argb(62, 204, 175, 111)
        canvas.drawCircle(cx, cy, side * .045f, paint)
        canvas.drawCircle(cx, cy, side * .060f, paint)
        paint.strokeWidth = dp(3)
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        canvas.save()
        canvas.clipRect(leftEdge, topEdge, leftEdge + side, topEdge + side)
        for ((color, path) in paths) {
            paint.color = color
            canvas.drawPath(path, paint)
        }
        canvas.restore()
        val r = side * .35f
        resultColor?.let {
            paint.color = it
            paint.strokeWidth = dp(3)
            canvas.drawCircle(cx, cy, r, paint)
        }
        val glyphRadius = glyphRadius()
        for (i in elements.indices) {
            val n = node(i)
            val rings = VisitRings.count(draft, elements[i])
            val chosen = rings > 0
            paint.color = if (chosen) Color.argb(200, 65, 53, 28) else Color.argb(150, 15, 20, 25)
            paint.style = Paint.Style.FILL
            canvas.drawCircle(n.x, n.y, glyphRadius + dp(5), paint)
            if (chosen) {
                paint.style = Paint.Style.STROKE
                paint.color = colors[i]
                paint.strokeWidth = dp(2).coerceAtLeast(1f)
                repeat(rings) { ring ->
                    canvas.drawCircle(n.x, n.y, glyphRadius + dp(4) + ring * dp(3), paint)
                }
            }
            paint.style = Paint.Style.STROKE
            paint.color = colors[i]
            paint.strokeWidth = dp(2)
            if (i == 0) {
                canvas.drawCircle(n.x, n.y, glyphRadius, paint)
                for (j in 0..7) {
                    val a = j * Math.PI / 4
                    canvas.drawLine(n.x, n.y, n.x + glyphRadius*cos(a).toFloat(),
                        n.y + glyphRadius*sin(a).toFloat(), paint)
                }
            } else {
                val direction = if (i == 1 || i == 3) 1f else -1f
                val path = Path().apply {
                    moveTo(n.x, n.y + direction * glyphRadius)
                    lineTo(n.x - glyphRadius, n.y - direction * glyphRadius * .65f)
                    lineTo(n.x + glyphRadius, n.y - direction * glyphRadius * .65f)
                    close()
                }
                canvas.drawPath(path, paint)
                if (i >= 3) canvas.drawLine(n.x-glyphRadius*.7f, n.y,
                    n.x+glyphRadius*.7f, n.y, paint)
            }
        }
        paint.style = Paint.Style.FILL
    }
}
