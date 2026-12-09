package io.github.devileyes.opticaldemo

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import kotlin.math.min
import kotlin.math.roundToInt

/** Isolated decorative layer in the local screen composition.
 * Fixed to the seal centre. Does not intercept input or inspect its background.
 */
class CentralVfxView(context: Context) : View(context) {
    private val timeline = CentralVfxTimeline()
    private val bitmaps = mapOf(
        CentralVfxTimeline.Art.CORE to R.drawable.sphere_ref_43,
        CentralVfxTimeline.Art.MEDIUM to R.drawable.sphere_ref_37,
        CentralVfxTimeline.Art.SPHERE to R.drawable.sphere_ref_36,
        CentralVfxTimeline.Art.POINT to R.drawable.sphere_ref_35,
        CentralVfxTimeline.Art.BLOOM to R.drawable.vfx_ref_32,
        CentralVfxTimeline.Art.RINGS_B to R.drawable.vfx_ref_42,
        CentralVfxTimeline.Art.RINGS_A to R.drawable.vfx_ref_30,
        CentralVfxTimeline.Art.FADE_RINGS to R.drawable.vfx_ref_19
    ).mapValues { (_, id) -> BitmapFactory.decodeResource(resources, id) }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bounds = RectF()

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun beginAttempt() {
        timeline.beginAttempt()
        invalidate()
    }

    fun finishAttempt(success: Boolean, now: Long) {
        timeline.finishAttempt(success, now)
        invalidate()
    }

    fun pausePlayback(now: Long) {
        timeline.pause(now)
        invalidate()
    }

    fun resumePlayback(now: Long) {
        timeline.resume(now)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val layers = timeline.sample(SystemClock.elapsedRealtime())
        if (layers.isEmpty()) return
        // Same centre and inner-circle diameter as the existing SealHud.
        // Broad artwork stays within the square screen composition.
        val diameter = min(width, height) * .58f
        val cx = width / 2f
        val cy = height / 2f
        if (diameter > 0f) {
            for (layer in layers) {
                val bitmap = bitmaps[layer.art] ?: continue
                val radius = diameter * layer.scale / 2f
                bounds.set(cx - radius, cy - radius, cx + radius, cy + radius)
                paint.alpha = (255f * layer.alpha).roundToInt().coerceIn(0, 255)
                canvas.drawBitmap(bitmap, null, bounds, paint)
            }
        }
        postInvalidateOnAnimation()
    }
}
