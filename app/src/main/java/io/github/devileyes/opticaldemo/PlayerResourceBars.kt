package io.github.devileyes.opticaldemo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import io.github.devileyes.opticaldemo.game.Pool
import io.github.devileyes.opticaldemo.game.Resources
import kotlin.math.roundToInt

/** Display-only player resource bars. Physical pixels, not dp, along X. */
class PlayerResourceBars(context: Context) : View(context) {
    companion object {
        const val WIDTH_PX = HudGeometry.PLAYER_WIDTH_PX
        fun artwork(context: Context, relative: String): Bitmap =
            context.assets.open("art09/hud_minimal/v0.2/" + relative).use {
                requireNotNull(BitmapFactory.decodeStream(it, null,
                    BitmapFactory.Options().apply { inScaled = false }))
            }
    }

    private val track = artwork(context, "bars/shared_track.png")
    private val fills = listOf("health", "shield", "prana").map { artwork(context, "bars/" + it + "_fill.png") }
    private val paint = Paint().apply { isFilterBitmap = false; isAntiAlias = false }
    private var values: Resources? = null

    init {
        contentDescription = "Шкалы игрока"
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        isClickable = false
        isFocusable = false
    }

    fun render(next: Resources) {
        if (values != next) {
            values = next
            invalidate()
        }
    }

    private fun fraction(pool: Pool): Float =
        if (pool.maximum <= 0) 0f else (pool.current.toFloat() / pool.maximum).coerceIn(0f, 1f)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width != WIDTH_PX || height <= 0) return
        canvas.drawBitmap(track, null, Rect(0, 0, WIDTH_PX, height), paint)
        val current = values ?: return
        val pools = listOf(current.health, current.shield, current.manaHalf)
        fills.forEachIndexed { index, image ->
            val x = index * (HudGeometry.STRIPE_PX + HudGeometry.GAP_PX)
            val top = height - (height * fraction(pools[index])).roundToInt()
            if (top < height) {
                val save = canvas.save()
                canvas.clipRect(x, top, x + HudGeometry.STRIPE_PX, height)
                canvas.drawBitmap(image, null, Rect(x, 0, x + HudGeometry.STRIPE_PX, height), paint)
                canvas.restoreToCount(save)
            }
        }
    }
}
