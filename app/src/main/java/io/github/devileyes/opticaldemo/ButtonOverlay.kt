package io.github.devileyes.opticaldemo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

internal class ButtonOverlay(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val density = resources.displayMetrics.density
    private val accent = Color.rgb(131, 231, 203)

    var active = false
        set(value) {
            field = value
            invalidate()
        }

    var confirmed = false
        set(value) {
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val centerX = width / 2f
        val centerY = height / 2f
        val radius = minOf(width, height) * BUTTON_DIAMETER / 2

        if (confirmed) {
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(150, 131, 231, 203)
            canvas.drawCircle(centerX, centerY, radius, paint)
        }

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 6 * density
        paint.color = Color.argb(180, 8, 24, 26)
        canvas.drawCircle(centerX, centerY, radius, paint)
        paint.strokeWidth = 2.5f * density
        paint.color = if (active) accent else Color.WHITE
        canvas.drawCircle(centerX, centerY, radius, paint)
    }
}
