package io.github.devileyes.opticaldemo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import kotlin.math.min

/** Independent visual presentation of the existing cast timer, not a second timer. */
class CastRingView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private var fraction = 0f
    private var tint = 0
    private var shown = false
    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    fun render(active: Boolean, progress: Float, color: Int) {
        shown = active
        fraction = progress.coerceIn(0f, 1f)
        tint = color
        invalidate()
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!shown) return
        val r = min(width, height) * .35f
        val x = width / 2f
        val y = height / 2f
        paint.color = tint
        paint.strokeWidth = resources.displayMetrics.density * 4f
        canvas.drawArc(x-r, y-r, x+r, y+r, -90f, 360f*fraction, false, paint)
    }
}
