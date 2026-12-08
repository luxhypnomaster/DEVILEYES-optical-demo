package io.github.devileyes.opticaldemo

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import io.github.devileyes.opticaldemo.game.Principle

/** Additional static decorative contour, above all layers of the on-screen seal.
 * Selection and reset come from the same accepted draft as the existing blue halo.
 * No independent animation, timer, input, or gameplay state.
 */
class PersonalHaloView(
    context: Context,
    private val selected: () -> Principle?,
    private val selectedBounds: () -> RectF?
) : View(context) {
    private val bitmaps = mapOf(
        Principle.DEATH to R.drawable.principle_halo_death,
        Principle.LIGHT to R.drawable.principle_halo_light,
        Principle.LIFE to R.drawable.principle_halo_life,
        Principle.DARKNESS to R.drawable.principle_halo_darkness
    ).mapValues { (_, id) -> requireNotNull(BitmapFactory.decodeResource(resources, id)) }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val principle = selected() ?: return
        val bounds = selectedBounds() ?: return
        val image = bitmaps[principle] ?: return
        val radius = bounds.width() * .8f
        val x = bounds.centerX()
        val y = bounds.centerY()
        canvas.drawBitmap(image, null, RectF(x - radius, y - radius, x + radius, y + radius), paint)
    }
}
