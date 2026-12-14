package io.github.devileyes.opticaldemo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import io.github.devileyes.opticaldemo.game.CharacterProfile
import io.github.devileyes.opticaldemo.game.DevelopmentDirection
import io.github.devileyes.opticaldemo.game.Pool
import io.github.devileyes.opticaldemo.game.Resources

/** Functional layout matching the approved reference's row order.
 * Decorative resources from 09 are not baked into numeric or touch elements.
 */
internal class CharacterDevelopmentFallbackView(
    context: Context,
    private val profile: () -> CharacterProfile,
    private val currentResources: () -> Resources,
    private val canSpend: () -> Boolean,
    private val storageMessage: () -> String?,
    private val onSpend: (DevelopmentDirection) -> Boolean,
    onMenu: () -> Unit,
    onGame: () -> Unit,
    star: Bitmap
) : LinearLayout(context) {
    private val gold = 0xffefd39b.toInt()
    private val muted = 0xffaaa399.toInt()
    private val header = LinearLayout(context).apply { orientation = VERTICAL }
    private val body = LinearLayout(context).apply { orientation = VERTICAL }
    private val scroll = ScrollView(context).apply {
        isFillViewport = true
        addView(body, android.widget.FrameLayout.LayoutParams(-1, -2))
    }

    init {
        orientation = VERTICAL
        setPadding(dp(6), dp(4), dp(6), dp(4))
        setBackgroundColor(0xff171619.toInt())
        val top = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(Button(context).apply {
            text = "←"
            contentDescription = "В главное меню"
            isAllCaps = false
            setOnClickListener { onMenu() }
        }, LayoutParams(dp(54), dp(48)))
        top.addView(label("Развитие персонажа", 19f, true), LayoutParams(0, -2, 1f))
        addView(top, LayoutParams(-1, -2))
        addView(header, LayoutParams(-1, -2))
        addView(scroll, LayoutParams(-1, 0, 1f))
        addView(ImageButton(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Вернуться в игру"
            setImageBitmap(star)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            setOnClickListener { onGame() }
        }, LayoutParams(dp(64), dp(64)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        refresh()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + .5f).toInt()
    private fun label(value: String, size: Float, bold: Boolean = false, color: Int = gold) =
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
        }

    private fun panel(enabled: Boolean) = GradientDrawable().apply {
        setColor(if (enabled) 0xff292322.toInt() else 0xff202022.toInt())
        setStroke(dp(1), if (enabled) 0xffa07b40.toInt() else 0xff534b43.toInt())
        cornerRadius = dp(4).toFloat()
    }

    private fun half(value: Int) = (value / 2).toString() + if (value % 2 == 0) "" else ",5"

    fun refresh() {
        val p = profile()
        val r = currentResources()
        val oldScroll = scroll.scrollY
        header.removeAllViews()
        body.removeAllViews()
        val totals = LinearLayout(context)
        totals.addView(label("Уровень " + p.level, 16f, true), LayoutParams(0, -2, 1f))
        totals.addView(label("Свободные очки " + p.points, 16f, true), LayoutParams(0, -2, 1f))
        header.addView(totals)
        val threshold = CharacterProfile.threshold(p.level)
        header.addView(label("Опыт " + p.xp + " / " + threshold, 14f))
        header.addView(ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progress = (p.xp.toDouble() / threshold.toDouble() * 1000).toInt()
            contentDescription = "Опыт текущего уровня"
        }, LayoutParams(-1, dp(12)))
        storageMessage()?.let { header.addView(label(it, 12f, false, 0xffffb69b.toInt())) }
        val directions = DevelopmentDirection.values().toList()
        group("Характеристики", directions.subList(0, 4), p, r)
        group("Высшие принципы", directions.subList(4, 8), p, r)
        group("Стихии", directions.subList(8, 14), p, r)
        scroll.post { scroll.scrollTo(0, oldScroll) }
    }

    private fun group(name: String, directions: List<DevelopmentDirection>, p: CharacterProfile, r: Resources) {
        body.addView(label(name, 16f, true).apply { setPadding(0, dp(6), 0, dp(4)) })
        for (pair in directions.chunked(2)) {
            val row = LinearLayout(context).apply { isBaselineAligned = false }
            for (direction in pair) row.addView(card(direction, p, r),
                LayoutParams(0, -1, 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
            // Wrap each row; both equal-width cards have the same height.
            body.addView(row, LayoutParams(-1, -2))
        }
    }

    private fun card(d: DevelopmentDirection, p: CharacterProfile, r: Resources): LinearLayout =
        LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = panel(d.enabled)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            addView(label(d.label, 14f, true))
            if (d.enabled) {
                val rank = p.rank(d)
                val details = when(d) {
                    DevelopmentDirection.HEALTH -> poolDetails(r.health, p.healthBase, false)
                    DevelopmentDirection.SHIELD -> poolDetails(r.shield, p.shieldBase, false)
                    DevelopmentDirection.MANA -> poolDetails(r.manaHalf, p.manaBaseHalf, true)
                    DevelopmentDirection.REGEN -> half(p.regenHalf) + "/с\nЕстественное восстановление"
                    else -> ""
                }
                addView(label("Ранг " + rank, 12f))
                addView(label(details, 12f), LayoutParams(-1, -2))
                addView(label(if (d == DevelopmentDirection.REGEN) "След. +0,5/с · 1 очко" else "След. +1 · 1 очко", 11f))
                addView(Button(context).apply {
                    text = "+"
                    isAllCaps = false
                    contentDescription = "Повысить: " + d.label + ", 1 очко"
                    isEnabled = p.points > 0 && canSpend()
                    setOnClickListener { if (onSpend(d)) refresh() }
                    minHeight = 0
                    minimumHeight = 0
                    setPadding(0, 0, 0, 0)
                }, LayoutParams(dp(54), dp(48)))
            } else {
                val explanation = when {
                    d == DevelopmentDirection.BLOOD -> "Будущая специализация"
                    d.ordinal < DevelopmentDirection.FIRE.ordinal -> "Будущее развитие принципа"
                    else -> "Будущее развитие стихии"
                }
                addView(label(explanation, 11f, false, muted))
                addView(label("Ранг 0 · Недоступно", 12f, false, muted))
                addView(Button(context).apply {
                    text = "+"
                    contentDescription = d.label + ": недоступно"
                    isEnabled = false
                    minHeight = 0
                    minimumHeight = 0
                    setPadding(0, 0, 0, 0)
                }, LayoutParams(dp(54), dp(48)))
            }
        }

    private fun poolDetails(pool: Pool, base: Int, halfUnits: Boolean): String {
        fun number(n: Int) = if (halfUnits) half(n) else n.toString()
        return "Пост. " + number(base) + " · врем. +" + number((pool.maximum - base).coerceAtLeast(0)) +
            "\nТек. " + number(pool.current) + "/" + number(pool.maximum)
    }
}
