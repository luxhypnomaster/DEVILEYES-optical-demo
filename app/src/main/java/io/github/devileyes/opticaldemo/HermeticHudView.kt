package io.github.devileyes.opticaldemo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Decorative game seal; no camera-coordinate input or interaction with physical objects. */
internal class HermeticHudView(context: Context) : View(context) {
    private val gold = Color.rgb(238, 199, 123)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val labels = arrayOf(
        context.getString(R.string.game_aether), context.getString(R.string.game_water),
        context.getString(R.string.game_fire), context.getString(R.string.game_earth),
        context.getString(R.string.game_air)
    )
    private val colors = intArrayOf(0xFFF4F3ED.toInt(), 0xFF4598ED.toInt(),
        0xFFF04438.toInt(), 0xFFB07A4D.toInt(), 0xFFF1D34E.toInt())
    private val powers = arrayOf(
        context.getString(R.string.game_death), context.getString(R.string.game_light),
        context.getString(R.string.game_darkness), context.getString(R.string.game_life)
    )

    init {
        contentDescription = context.getString(R.string.game_hud_description)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val side = minOf(width.toFloat(), height.toFloat())
        if (side <= 0f) return
        canvas.save()
        canvas.translate((width - side) / 2f, (height - side) * 0.28f)
        canvas.scale(side / 1000f, side / 1000f)

        stroke(gold, 3f)
        canvas.drawRect(10f, 10f, 990f, 990f, paint)
        stroke(gold, 1.4f)
        canvas.drawRect(22f, 22f, 978f, 978f, paint)
        canvas.drawCircle(500f, 500f, 420f, paint)
        canvas.drawCircle(500f, 500f, 405f, paint)
        canvas.drawCircle(500f, 500f, 212f, paint)

        power(canvas, 110f, 110f, powers[0], 0)
        power(canvas, 890f, 110f, powers[1], 1)
        power(canvas, 110f, 870f, powers[2], 2)
        power(canvas, 890f, 870f, powers[3], 3)

        for (i in labels.indices) {
            val angle = -PI / 2 + i * 2 * PI / 5
            val x = 500f + (300 * cos(angle)).toFloat()
            val y = 500f + (300 * sin(angle)).toFloat()
            stroke(colors[i], 2.5f)
            canvas.drawCircle(x, y, 48f, paint)
            if (i == 0) {
                canvas.drawCircle(x, y, 28f, paint)
                for (j in 0 until 8) {
                    val a = j * PI / 4
                    canvas.drawLine(x, y, x + (28 * cos(a)).toFloat(),
                        y + (28 * sin(a)).toFloat(), paint)
                }
            } else {
                val up = i == 2 || i == 4
                val sign = if (up) -1f else 1f
                path.reset()
                path.moveTo(x, y + 29f * sign)
                path.lineTo(x - 30f, y - 22f * sign)
                path.lineTo(x + 30f, y - 22f * sign)
                path.close()
                canvas.drawPath(path, paint)
                if (i == 3 || i == 4) canvas.drawLine(x - 24f, y, x + 24f, y, paint)
            }
            label(canvas, labels[i], x, y + 79f, 24f, colors[i])
        }
        // No persistent connecting lines or crosshair in the idle presentation.
        canvas.restore()
    }

    private fun power(canvas: Canvas, x: Float, y: Float, name: String, kind: Int) {
        stroke(gold, 2.5f)
        canvas.drawCircle(x, y, 62f, paint)
        when (kind) {
            0 -> { // Stylized skull placeholder.
                canvas.drawOval(x - 30, y - 33, x + 30, y + 24, paint)
                canvas.drawRect(x - 16, y + 12, x + 16, y + 35, paint)
                canvas.drawCircle(x - 12, y - 5, 6f, paint)
                canvas.drawCircle(x + 12, y - 5, 6f, paint)
            }
            1 -> {
                canvas.drawCircle(x, y, 22f, paint)
                for (i in 0 until 8) {
                    val a = i * PI / 4
                    canvas.drawLine(x + (29 * cos(a)).toFloat(), y + (29 * sin(a)).toFloat(),
                        x + (46 * cos(a)).toFloat(), y + (46 * sin(a)).toFloat(), paint)
                }
            }
            2 -> {
                canvas.drawCircle(x, y, 19f, paint)
                canvas.drawOval(x - 45, y - 14, x + 45, y + 14, paint)
            }
            else -> {
                canvas.drawLine(x, y + 38, x, y - 28, paint)
                canvas.drawLine(x, y, x - 28, y - 20, paint)
                canvas.drawLine(x, y, x + 28, y - 20, paint)
                canvas.drawOval(x - 39, y - 39, x + 39, y + 8, paint)
            }
        }
        label(canvas, name, x, y + 92, 24f, gold)
    }

    private fun stroke(color: Int, width: Float) {
        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width
    }

    private fun label(canvas: Canvas, text: String, x: Float, y: Float, size: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        paint.textSize = size
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.SERIF
        paint.setShadowLayer(4f, 0f, 1f, Color.BLACK)
        canvas.drawText(text, x, y, paint)
        paint.clearShadowLayer()
    }
}
