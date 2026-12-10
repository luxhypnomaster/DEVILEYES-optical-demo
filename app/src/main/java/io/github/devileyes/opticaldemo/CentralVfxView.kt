package io.github.devileyes.opticaldemo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.View
import java.io.InputStream
import java.io.SequenceInputStream
import java.util.Enumeration
import java.util.zip.ZipInputStream
import kotlin.math.min
import kotlin.math.roundToInt

/** Isolated decorative layer, fixed to the seal centre. No inputs or game mutations. */
class CentralVfxView(context: Context) : View(context) {
    private val timeline = CentralVfxTimeline()
    private var bitmaps: Map<String, Bitmap> = emptyMap()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bounds = RectF()

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        val assets = context.applicationContext.assets
        val ui = Handler(Looper.getMainLooper())
        // PNG alpha is already authored at 50%; select 30 by changing DEFAULT_OPACITY.
        // Load just the selected set once, outside the UI thread.
        Thread({
            val opacity = CentralVfxTimeline.DEFAULT_OPACITY
            val prefix = "variants_" + opacity + "/"
            val loaded = mutableMapOf<String, Bitmap>()
            try {
                val parts = object : Enumeration<InputStream> {
                    private var next = 0
                    override fun hasMoreElements(): Boolean = next < CentralVfxTimeline.PART_COUNT
                    override fun nextElement(): InputStream {
                        if (!hasMoreElements()) throw NoSuchElementException()
                        return assets.open(CentralVfxTimeline.partPath(opacity, next++))
                    }
                }
                ZipInputStream(SequenceInputStream(parts)).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        require(!entry.isDirectory && entry.name.startsWith(prefix))
                        val key = entry.name.removePrefix(prefix)
                        require(key in CentralVfxTimeline.expectedKeys && key !in loaded)
                        val bytes = zip.readBytes()
                        val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
                        val dimension = if (key.startsWith("core_clip/")) 320 else 812
                        if (bitmap.width != dimension || bitmap.height != dimension || !bitmap.hasAlpha()) {
                            bitmap.recycle()
                            error("Unexpected decorative artwork dimensions or alpha")
                        }
                        loaded[key] = bitmap
                        zip.closeEntry()
                    }
                }
                require(loaded.keys == CentralVfxTimeline.expectedKeys)
                ui.post { bitmaps = loaded.toMap() }
            } catch (e: Exception) {
                loaded.values.forEach { it.recycle() }
                Log.e("CentralVfx", "Review artwork unavailable; skip decorative playback", e)
            }
        }, "pk034-art-decode").apply { isDaemon = true; start() }
    }

    fun beginAttempt() {
        timeline.beginAttempt()
        invalidate()
    }

    fun resetSession() {
        timeline.resetSession()
        invalidate()
    }

    fun finishAttempt(success: Boolean, now: Long) {
        // Do not introduce the visual halfway through an episode if loading is late.
        timeline.finishAttempt(success && bitmaps.keys == CentralVfxTimeline.expectedKeys, now)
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
        val diameter = min(width, height) * .58f
        val cx = width / 2f
        val cy = height / 2f
        if (diameter > 0f) {
            for (layer in layers) {
                val bitmap = bitmaps[layer.key] ?: continue
                val radius = diameter * layer.scale / 2f
                bounds.set(cx - radius, cy - radius, cx + radius, cy + radius)
                // Envelope only: do not multiply the prepared 50% or 30% alpha again.
                paint.alpha = (255f * layer.alpha).roundToInt().coerceIn(0, 255)
                canvas.drawBitmap(bitmap, null, bounds, paint)
            }
        }
        postInvalidateOnAnimation()
    }
}
