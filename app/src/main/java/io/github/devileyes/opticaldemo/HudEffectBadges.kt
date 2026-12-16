package io.github.devileyes.opticaldemo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.github.devileyes.opticaldemo.game.Resources

/** Three original horizontal mini PNGs, clipped to actual resource fractions. */
class EntityMiniBars(context: Context) : View(context) {
    private val fills = listOf("health", "shield", "prana").map {
        PlayerResourceBars.artwork(context, "bars/" + it + "_mini.png")
    }
    private val paint = Paint().apply { isFilterBitmap = false; isAntiAlias = false }
    private var values: Resources? = null
    init {
        contentDescription = "Шкалы существа"
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        isClickable = false
        isFocusable = false
    }
    fun render(next: Resources?) {
        if (values != next) {
            values = next
            invalidate()
        }
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height < 8) return
        val top = (height - 8) / 2
        val pools = HudReadout.pools(values)
        fills.forEachIndexed { index, image ->
            val y = top + index * 3
            val dest = Rect(0, y, width, y + 2)
            paint.alpha = 48
            canvas.drawBitmap(image, null, dest, paint)
            paint.alpha = 255
            val filled = HudReadout.filledPixels(pools[index], width)
            if (filled > 0) {
                val save = canvas.save()
                canvas.clipRect(0, y, filled, y + 2)
                canvas.drawBitmap(image, null, dest, paint)
                canvas.restoreToCount(save)
            }
        }
    }
}

/** Separate badges, no independent clocks, no input actions. */
class HudEffectBadges(context: Context, private val title: String, private val compact: Boolean) :
    LinearLayout(context) {
    private val outline = PlayerResourceBars.artwork(context, "card/effect_outline.png")
    private var displayed: List<HudReadout.Effect>? = null
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + .5f).toInt()
    init {
        orientation = if (compact) VERTICAL else HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        render(emptyList())
    }
    fun render(effects: List<HudReadout.Effect>) {
        if (displayed == effects) return
        displayed = effects.toList()
        removeAllViews()
        contentDescription = title + if (effects.isEmpty()) ": нет" else ": " + effects.size
        if (effects.isEmpty() && !compact) {
            addView(TextView(context).apply {
                text = "Нет активных эффектов"
                textSize = 11f
                setTextColor(0xfff5e8c7.toInt())
                gravity = Gravity.CENTER_VERTICAL
                setShadowLayer(1f, 0f, 1f, Color.BLACK)
                setSingleLine(true)
            }, LayoutParams(-2, -1))
        }
        effects.forEach { effect ->
            val description = effect.sign + " " + effect.name + " · " + effect.seconds + " с"
            val badge = FrameLayout(context).apply {
                contentDescription = description
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
                isClickable = false
                isFocusable = false
            }
            badge.addView(ImageView(context).apply {
                setImageBitmap(outline)
                scaleType = ImageView.ScaleType.FIT_XY
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }, FrameLayout.LayoutParams(-1, -1))
            badge.addView(TextView(context).apply {
                text = if (compact) effect.sign + effect.name.take(2) + "\n" + effect.seconds + "с" else description
                textSize = if (compact) 9f else 11f
                setTextColor(0xfff5e8c7.toInt())
                gravity = Gravity.CENTER
                includeFontPadding = false
                setShadowLayer(1f, 0f, 1f, Color.BLACK)
                setPadding(dp(3), 0, dp(3), 0)
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }, FrameLayout.LayoutParams(-2, -1, Gravity.CENTER))
            if (compact) addView(badge, LayoutParams(-1, 0, 1f))
            else {
                // A fixed-height outline; width is determined by the full text.
                addView(badge, LayoutParams(-2, -1).apply { rightMargin = dp(4) })
            }
        }
    }
}
