package io.github.devileyes.opticaldemo

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.github.devileyes.opticaldemo.game.Resources

/** Presentation capacity only. The session still supplies exactly one existing creature card. */
class EntityPortraitStrip(context: Context) : HorizontalScrollView(context) {
    companion object { const val MAX_CARDS = 10 }
    private val cards = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
    init {
        isHorizontalScrollBarEnabled = false
        isFillViewport = false
        addView(cards, FrameLayout.LayoutParams(-2, -2))
    }

    fun setCards(items: List<EntityPortraitCard>) {
        require(items.size <= MAX_CARDS && items.distinct().size == items.size)
        cards.removeAllViews()
        items.forEach { card ->
            cards.addView(card, LinearLayout.LayoutParams(card.cardWidth, card.cardHeight))
        }
    }
}

/** Existing 09/07 frame, portrait and icons; no state mutation or event generation. */
class EntityPortraitCard(
    context: Context,
    name: String,
    portraitPath: String,
    portraitDescription: String
) : FrameLayout(context) {
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + .5f).toInt()
    val cardWidth = dp(216)
    val cardHeight = (cardWidth * 132f / 360f + .5f).toInt()
    private val amounts = mutableListOf<TextView>()
    private val names = listOf("Здоровье существа", "Щит существа", "Прана существа")
    private fun caption(size: Float) = TextView(context).apply {
        textSize = size
        setTextColor(0xfff5e8c7.toInt())
        setShadowLayer(1f, 0f, 1f, Color.BLACK)
        includeFontPadding = false
        setSingleLine(true)
        gravity = Gravity.CENTER_VERTICAL
    }

    init {
        setBackgroundColor(Color.TRANSPARENT)
        addView(ImageView(context).apply {
            setImageBitmap(PlayerResourceBars.artwork(context, "card/frame.png"))
            scaleType = ImageView.ScaleType.FIT_XY
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(-1, -1))
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        row.addView(ImageView(context).apply {
            setImageBitmap(PlayerResourceBars.artwork(context, portraitPath))
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = portraitDescription
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }, LinearLayout.LayoutParams(dp(54), dp(54)))
        val details = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(5), 0, 0, 0)
        }
        details.addView(caption(13f).apply { text = name }, LinearLayout.LayoutParams(-1, -2))
        listOf("health", "shield", "prana_rainbow").forEach { icon ->
            val resourceRow = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
            resourceRow.addView(ImageView(context).apply {
                setImageBitmap(PlayerResourceBars.artwork(context, "icons/" + icon + ".png"))
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(14), dp(14)))
            val amount = caption(12f).apply { setPadding(dp(4), 0, 0, 0) }
            amounts.add(amount)
            resourceRow.addView(amount, LinearLayout.LayoutParams(-2, -2))
            details.addView(resourceRow, LinearLayout.LayoutParams(-1, -2))
        }
        row.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
        addView(row, FrameLayout.LayoutParams(-1, -1))
        render(null)
    }

    fun render(values: Resources?) {
        fun number(value: Int, halfUnits: Boolean): String =
            if (!halfUnits) value.toString() else (value / 2).toString() + if (value % 2 == 0) "" else ",5"
        val pools = listOf(values?.health, values?.shield, values?.manaHalf)
        amounts.forEachIndexed { index, view ->
            val amount = pools[index]?.let {
                number(it.current, index == 2) + "/" + number(it.maximum, index == 2)
            } ?: "—"
            if (view.text.toString() != amount) {
                view.text = amount
                view.contentDescription = names[index] + ": " + amount
            }
        }
    }
}
