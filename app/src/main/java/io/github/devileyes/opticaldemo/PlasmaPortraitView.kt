package io.github.devileyes.opticaldemo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import io.github.devileyes.opticaldemo.game.ScenePhase
import io.github.devileyes.opticaldemo.game.SceneSnapshot
import java.util.concurrent.Executors
import kotlin.math.min

/** Non-interactive decorative viewport. No game transactions or external inputs. */
class PlasmaPortraitView(context: Context) : View(context) {
    private val ui = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val choice = PlasmaPortraitChoice()
    private var frames: List<Bitmap>? = null
    private var disposed = false
    private var elapsed: Long? = null
    private var objectScaleFactor = .45f
    private var source: View? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val mask = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val bounds = RectF()
    private val sourceLocation = IntArray(2)
    private val viewportLocation = IntArray(2)

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        // Decode the entire short sequence off the UI thread, so the join is atomic.
        worker.execute {
            val decoded = mutableListOf<Bitmap>()
            val success = try {
                for (i in PlasmaPortraitTimeline.FIRST_FRAME..PlasmaPortraitTimeline.LAST_FRAME) {
                    val bitmap = context.assets.open(PlasmaPortraitTimeline.framePath(i)).use {
                        requireNotNull(BitmapFactory.decodeStream(it))
                    }
                    require(bitmap.width == 360 && bitmap.height == 640)
                    decoded.add(bitmap)
                }
                true
            } catch (e: Exception) {
                Log.e("PlasmaPortrait", "Decorative final unavailable; retain original clip", e)
                false
            }
            ui.post {
                if (!disposed && success) frames = decoded.toList()
                else decoded.forEach { it.recycle() }
            }
        }
    }

    /** Return true only during the selected replacement interval. */
    fun renderScene(scene: SceneSnapshot, sourceView: View, visible: Boolean): Boolean {
        val selected = choice.select(scene.phase == ScenePhase.ESSENCE_ABSORPTION, frames != null)
        val final = selected && PlasmaPortraitTimeline.frameIndex(scene.elapsedMs) != null
        source = sourceView
        objectScaleFactor = RysminogTimeline.sceneScale(scene.distanceMilli)
        val next = if (final && visible) scene.elapsedMs else null
        if (elapsed != next) {
            elapsed = next
            invalidate()
        }
        return final
    }

    fun dispose() {
        disposed = true
        elapsed = null
        source = null
        frames = null
        worker.shutdownNow()
        invalidate()
    }

    private fun feather(canvas: Canvas, x1: Float, y1: Float, x2: Float, y2: Float,
                        gx1: Float, gy1: Float, gx2: Float, gy2: Float) {
        mask.shader = LinearGradient(gx1, gy1, gx2, gy2, Color.TRANSPARENT,
            Color.WHITE, Shader.TileMode.CLAMP)
        canvas.drawRect(x1, y1, x2, y2, mask)
        mask.shader = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val time = elapsed ?: return
        val view = source ?: return
        val index = PlasmaPortraitTimeline.frameIndex(time) ?: return
        val bitmap = frames?.getOrNull(index - PlasmaPortraitTimeline.FIRST_FRAME) ?: return
        view.getLocationInWindow(sourceLocation)
        getLocationInWindow(viewportLocation)
        val p = PlasmaPortraitTimeline.placement(time, width.toFloat(), height.toFloat(),
            (sourceLocation[0] - viewportLocation[0]).toFloat(),
            (sourceLocation[1] - viewportLocation[1]).toFloat(),
            view.width.toFloat(), view.height.toFloat(), objectScaleFactor) ?: return
        bounds.set(p.left, p.top, p.left + p.width, p.top + p.height)
        val g = p.brightness
        paint.colorFilter = if (g > 1.001f) ColorMatrixColorFilter(floatArrayOf(
            g,0f,0f,0f,0f, 0f,g,0f,0f,0f, 0f,0f,g,0f,0f, 0f,0f,0f,1f,0f)) else null
        val featherWidth = min(p.width, p.height) * .10f
        val left = bounds.left > 0f
        val right = bounds.right < width
        val top = bounds.top > 0f
        val bottom = bounds.bottom < height
        val soften = featherWidth > 0f && (left || right || top || bottom)
        // Mask only interior edges during the growth. At full cover the
        // authored streams meet the real boundaries of the view naturally.
        val layer = if (soften) canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null) else -1
        canvas.drawBitmap(bitmap, null, bounds, paint)
        if (soften) {
            val l = bounds.left; val r = bounds.right
            val t = bounds.top; val b = bounds.bottom; val f = featherWidth
            if (left) feather(canvas, l,t,l+f,b, l,t,l+f,t)
            if (right) feather(canvas, r-f,t,r,b, r,t,r-f,t)
            if (top) feather(canvas, l,t,r,t+f, l,t,l,t+f)
            if (bottom) feather(canvas, l,b-f,r,b, l,b,l,b-f)
            canvas.restoreToCount(layer)
        }
    }
}
