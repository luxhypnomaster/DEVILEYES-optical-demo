package io.github.devileyes.opticaldemo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import io.github.devileyes.opticaldemo.game.Element
import io.github.devileyes.opticaldemo.game.FormulaPreview
import io.github.devileyes.opticaldemo.game.Principle
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.min

/** The geometry is decorative screen UI. It is not a camera coordinate system. */
class SealHud(context: Context, private val draft: FormulaPreview,
              onPrinciple: (Principle) -> Unit, onElement: (Element) -> Unit) : ViewGroup(context) {
    private val gold = Color.rgb(204, 175, 111)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val powers = listOf(Principle.DEATH, Principle.LIGHT, Principle.DARKNESS, Principle.LIFE)
    private val powerLabels = listOf("Смерть", "Свет", "Тьма", "Жизнь")
    private val elements = Element.values()
    private val glyphs = listOf("✳", "▽", "△", "▽̶", "△̶")
    private val labels = listOf("Эфир", "Вода", "Огонь", "Земля", "Воздух")
    private val colors = listOf(0xfff4f3ed.toInt(), 0xff4598ed.toInt(),
        0xfff04438.toInt(), 0xffb07a4d.toInt(), 0xfff1d34e.toInt())
    private var side = 0f
    private var leftEdge = 0f
    private var topEdge = 0f

    init {
        setWillNotDraw(false)
        powers.forEachIndexed { i, power ->
            addView(Button(context).apply {
                text = powerLabels[i]
                textSize = 10f
                isAllCaps = false
                minWidth = 0
                minHeight = 0
                setPadding(0, 0, 0, 0)
                setOnClickListener { onPrinciple(power) }
            })
        }
        elements.forEachIndexed { i, element ->
            addView(Button(context).apply {
                text = glyphs[i]
                contentDescription = labels[i]
                textSize = 24f
                setTextColor(colors[i])
                minWidth = 0
                minHeight = 0
                setPadding(0, 0, 0, 0)
                setOnClickListener { onElement(element) }
            })
        }
    }

    private fun dp(value: Int): Int = (resources.displayMetrics.density * value + .5f).toInt()
    private fun node(i: Int): Pair<Float, Float> {
        val angle = -Math.PI / 2 + i * 2 * Math.PI / 5
        val radius = side * .29f
        return Pair(leftEdge + side / 2 + radius * cos(angle).toFloat(),
            topEdge + side / 2 + radius * sin(angle).toFloat())
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val s = min(w, h)
        for (i in 0 until childCount) {
            val width = if (i < 4) min(dp(92), s / 3) else min(dp(54), s / 5)
            val height = min(dp(50), s / 5)
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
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
            val pos = if (i < 4) Pair(
                if (i % 2 == 0) leftEdge + cw / 2f else leftEdge + side - cw / 2f,
                if (i < 2) topEdge + ch / 2f else topEdge + side - ch / 2f
            ) else node(i - 4)
            val x = (pos.first - cw / 2f).toInt()
            val y = (pos.second - ch / 2f).toInt()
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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (side <= 0f) return
        paint.style = Paint.Style.STROKE
        paint.color = gold
        paint.strokeWidth = dp(1).toFloat()
        canvas.drawRect(leftEdge + 1, topEdge + 1, leftEdge + side - 1, topEdge + side - 1, paint)
        canvas.drawCircle(leftEdge + side / 2, topEdge + side / 2, side * .29f, paint)
        paint.strokeWidth = dp(2).toFloat()
        for (vertices in draft.figures + listOf(draft.current)) {
            for ((a, b) in vertices.zipWithNext()) {
                val start = node(a.ordinal)
                val end = node(b.ordinal)
                paint.color = colors[b.ordinal]
                canvas.drawLine(start.first, start.second, end.first, end.second, paint)
            }
        }
        paint.style = Paint.Style.FILL
    }
}
