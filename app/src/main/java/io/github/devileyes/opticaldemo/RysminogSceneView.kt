package io.github.devileyes.opticaldemo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import io.github.devileyes.opticaldemo.game.SceneSnapshot
import android.util.Log
import android.view.View
import java.util.concurrent.Executors
import kotlin.math.min

/** Screen-only fictional sprite. No camera inputs or physical coordinates. */
class RysminogSceneView(context: Context) : View(context) {
    private val ui = Handler(Looper.getMainLooper())
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val worker = Executors.newSingleThreadExecutor()
    private var frame: Bitmap? = null
    private var desiredKey: String? = null
    private var running = false
    private var disposed = false
    private var generation = 0L
    private var requested: String? = null
    private var busy = false
    private val tick = object : Runnable {
        override fun run() {
            if (!running || disposed) return
            val key = desiredKey
            if (!busy && key != null && key != requested) {
                busy = true
                requested = key
                val token = generation
                worker.execute {
                    val bitmap = try {
                        context.assets.open(key).use { BitmapFactory.decodeStream(it) }
                    } catch (e: Exception) {
                        Log.e("RysminogScene", "Unable to read virtual frame: $key", e)
                        null
                    }
                    ui.post {
                        busy = false
                        if (disposed || token != generation) {
                            bitmap?.recycle()
                        } else if (bitmap != null) {
                            frame = bitmap
                            invalidate()
                        } else {
                            // Avoid a silent retry loop on corrupt or missing resources.
                            pausePlayback()
                        }
                    }
                }
            }
            ui.postDelayed(this, 16L)
        }
    }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun renderScene(scene: SceneSnapshot) {
        val key = RysminogTimeline.sceneFrame(scene)
        if (key == null && desiredKey != null) {
            generation++
            requested = null
            frame = null
            invalidate()
        }
        desiredKey = key
    }

    fun resumePlayback() {
        if (running || disposed) return
        running = true
        ui.removeCallbacks(tick)
        ui.post(tick)
    }

    fun pausePlayback() {
        running = false
        generation++
        requested = null
        ui.removeCallbacks(tick)
    }

    fun dispose() {
        if (disposed) return
        pausePlayback()
        disposed = true
        worker.shutdownNow()
        frame = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val image = frame ?: return
        // Initial virtual scene scale; provisional 45% of the previous full-width rendering.
        val scale = min(width / 640f, height / 360f) * .45f
        val left = width / 2f - 320f * scale
        val top = height / 2f - 180f * scale
        canvas.drawBitmap(image, null, RectF(left, top, left + 640f * scale, top + 360f * scale), paint)
    }
}
