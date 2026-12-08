package io.github.devileyes.opticaldemo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.Button
import io.github.devileyes.opticaldemo.game.Element
import io.github.devileyes.opticaldemo.game.FormulaPreview
import io.github.devileyes.opticaldemo.game.Principle
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.min
import kotlin.math.hypot
import kotlin.math.ceil

/** Pure screen-space drawing. No access to camera pixels or hardware. */
class SealHud(context: Context, private val draft: FormulaPreview,
              private val onPrinciple: (Principle) -> Unit,
              private val onElement: (Element) -> Unit) : ViewGroup(context) {
    private val gold = Color.rgb(204, 175, 111)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val powers = listOf(Principle.DEATH, Principle.LIGHT, Principle.DARKNESS, Principle.LIFE)
    private val powerColors = listOf(Color.WHITE, 0xffffe39b.toInt(), 0xff9a70e4.toInt(), 0xff62cf82.toInt())
    private val labels = listOf("Смерть", "Свет", "Тьма", "Жизнь")
    private val elements = Element.values()
    private val colors = listOf(0xfff4f3ed.toInt(), 0xff4598ed.toInt(),
        0xfff04438.toInt(), 0xffb07a4d.toInt(), 0xfff1d34e.toInt())
    private val paths = mutableListOf<Pair<Int, Path>>()
    private var side = 0f
    private var leftEdge = 0f
    private var topEdge = 0f
    private var pointer = -1
    private var inside: Element? = null
    private var last: PointF? = null
    private var lastMid: PointF? = null
    private var ink: Path? = null
    private var inkColor = gold
    var progress = 0f
    var resultColor: Int? = null

    init {
        setWillNotDraw(false)
        isClickable = true
        powers.forEachIndexed { i, power ->
            addView(Button(context).apply {
                text = labels[i]
                textSize = 10f
                isAllCaps = false
                minWidth = 0
                minHeight = 0
                setPadding(0, 0, 0, 0)
                setOnClickListener { onPrinciple(power) }
            })
        }
    }

    private fun dp(value: Int): Float = resources.displayMetrics.density * value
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
        val s = min(w, h)
        for (i in 0 until childCount) {
            getChildAt(i).measure(
                MeasureSpec.makeMeasureSpec(min(dp(92).toInt(), s / 3), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(min(dp(50).toInt(), s / 5), MeasureSpec.EXACTLY))
        }
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        side = min(width, height).toFloat()
        leftEdge = (width - side) / 2
        topEdge = (height - side) / 2
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val cw = child.measuredWidth
            val ch = child.measuredHeight
            val x = (if (i % 2 == 0) leftEdge else leftEdge + side - cw).toInt()
            val y = (if (i < 2) topEdge else topEdge + side - ch).toInt()
            child.layout(x, y, x + cw, y + ch)
        }
    }
    fun refresh() {
        powers.forEachIndexed { i, power ->
            getChildAt(i).alpha = if (draft.principle == null || draft.principle == power) 1f else .65f
            getChildAt(i).isSelected = draft.principle == power
        }
        invalidate()
    }
    fun clearTrace() {
        paths.clear()
        endStroke()
        resultColor = null
        invalidate()
    }
    fun endStroke() {
        pointer = -1
        inside = null
        last = null
        lastMid = null
        ink = null
    }
    private fun sample(x: Float, y: Float) {
        if (!draft.active || side <= 0f) return
        val point = PointF(x, y)
        val hit = elements.firstOrNull {
            val n = node(it.ordinal)
            hypot((x - n.x).toDouble(), (y - n.y).toDouble()) <= min(dp(28), side * .095f)
        }
        val prev = last
        if (hit != null && hit != inside) {
            onElement(hit)
            inkColor = colors[hit.ordinal]
            ink = null
            lastMid = null
        }
        inside = hit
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
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!draft.active) return false
                pointer = event.getPointerId(0)
                parent?.requestDisallowInterceptTouchEvent(true)
                sample(event.x, event.y)
            }
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(pointer)
                if (index >= 0) {
                    for (i in 0 until event.historySize)
                        moveToSample(event.getHistoricalX(index, i), event.getHistoricalY(index, i))
                    moveToSample(event.getX(index), event.getY(index))
                }
            }
            MotionEvent.ACTION_UP -> {
                if (pointer >= 0) {
                    moveToSample(event.x, event.y)
                    last?.let { ink?.lineTo(it.x, it.y) }
                    performClick()
                }
                endStroke()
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
        paint.color = gold
        paint.strokeWidth = dp(1)
        canvas.drawRect(leftEdge + 1, topEdge + 1, leftEdge + side - 1, topEdge + side - 1, paint)
        canvas.drawCircle(cx, cy, side * .29f, paint)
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
        if (draft.active) {
            paint.color = powerColors[powers.indexOf(draft.principle).coerceAtLeast(0)]
            paint.strokeWidth = dp(4)
            canvas.drawArc(cx-r, cy-r, cx+r, cy+r, -90f, 360f * progress, false, paint)
        }
        resultColor?.let {
            paint.color = it
            paint.strokeWidth = dp(3)
            canvas.drawCircle(cx, cy, r, paint)
        }
        val glyphRadius = min(dp(15), side * .045f)
        for (i in elements.indices) {
            val n = node(i)
            paint.color = Color.argb(150, 15, 20, 25)
            paint.style = Paint.Style.FILL
            canvas.drawCircle(n.x, n.y, glyphRadius + dp(5), paint)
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
