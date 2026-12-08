package io.github.devileyes.opticaldemo

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.view.View
import io.github.devileyes.opticaldemo.game.CueEnvelope
import io.github.devileyes.opticaldemo.game.ResourceCue
import kotlin.math.hypot

/** Non-interactive decorative screen layer, below the readable HUD. */
class ResourceTintView(context: Context) : View(context) {
    private val envelope = CueEnvelope()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var lastCueAt: Long? = null
    private var pausedAt: Long? = null

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun showCue(cue: ResourceCue) {
        if (pausedAt != null || !isShown || !isAttachedToWindow) return
        if (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()) return
        val now = SystemClock.elapsedRealtime()
        val previous = lastCueAt
        // Do not turn rapid state changes into repetitive flashes.
        if (previous != null && now - previous < 650L) return
        lastCueAt = now
        envelope.show(cue, now)
        invalidate()
    }
    fun pauseEffects(now: Long) {
        if (pausedAt != null) return
        pausedAt = now
        envelope.pause(now)
        invalidate()
    }
    fun resumeEffects(now: Long) {
        val frozen = pausedAt ?: return
        lastCueAt = lastCueAt?.plus((now - frozen).coerceAtLeast(0L))
        pausedAt = null
        envelope.resume(now)
        invalidate()
    }
    fun stopEffects() {
        envelope.clear()
        invalidate()
    }
    override fun onDetachedFromWindow() {
        stopEffects()
        super.onDetachedFromWindow()
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (pausedAt != null) return
        val frame = envelope.sample(SystemClock.elapsedRealtime()) ?: return
        if (width <= 0 || height <= 0) return
        val (cue, alpha) = frame
        val radius = hypot(width.toDouble(), height.toDouble()).toFloat() / 2f
        val rgb = cue.rgb
        val edge = Color.argb(alpha, Color.red(rgb), Color.green(rgb), Color.blue(rgb))
        paint.shader = RadialGradient(width / 2f, height / 2f, radius,
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, edge),
            floatArrayOf(0f, .43f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        if (pausedAt == null) postInvalidateOnAnimation()
    }
}
