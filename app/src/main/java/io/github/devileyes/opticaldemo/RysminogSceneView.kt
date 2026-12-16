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
import io.github.devileyes.opticaldemo.game.ScenePhase
import android.util.Log
import android.view.View
import java.util.concurrent.Executors
import kotlin.math.min

/** Screen-only fictional sprite. No camera inputs or physical coordinates. */
class RysminogSceneView(context: Context) : View(context) {
    private val ui = Handler(Looper.getMainLooper())
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val worker = Executors.newSingleThreadExecutor()
    private data class DecodedFrame(val base: Bitmap, val water: Bitmap?)
    private var frame: DecodedFrame? = null
    private var desiredKey: Water4560Timeline.Frame? = null
    private var waterReady = runCatching {
        context.assets.list("wp04/water4560/v02").orEmpty().toSet() ==
            (0 until Water4560Timeline.FRAME_COUNT).map { Water4560Timeline.framePath(it).substringAfterLast('/') }.toSet()
    }.getOrDefault(false)
    private var scene = SceneSnapshot(ScenePhase.WAITING, 0L)
    private var portraitFinal = false
    private val clipCounts = mapOf("01_crawl" to 30, "09_spawn" to 30, "03_hit" to 30,
        "02_water_spit" to 30, "12_melee_attack" to 30,
        "10_shield_hit" to 30, "11_shield_break" to 30, "04_dematerialization" to 30, "05_essence_transition" to 30,
        "06_essence_idle" to 58, "07_essence_absorption" to 30)
    private val availableClips = clipCounts.filter { (name, count) ->
        runCatching { context.assets.list("wp04/frames/$name").orEmpty().count { it.endsWith(".png") } == count }
            .getOrDefault(false)
    }.keys.toMutableSet()
    private val captionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textAlign = Paint.Align.CENTER
        setShadowLayer(3f, 0f, 0f, android.graphics.Color.BLACK)
    }
    private var running = false
    private var disposed = false
    private var generation = 0L
    private var requested: Water4560Timeline.Frame? = null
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
                    fun decode(path: String, w: Int, h: Int): Bitmap? = try {
                        context.assets.open(path).use { BitmapFactory.decodeStream(it) }?.let {
                            if (it.width == w && it.height == h) it
                            else { it.recycle(); null }
                        }
                    } catch (e: Exception) {
                        Log.e("RysminogScene", "Unable to read virtual frame: $path", e)
                        null
                    }
                    val base = decode(key.base, 640, 360)
                    val water = if (base != null && key.water != null)
                        decode(key.water, Water4560Timeline.WIDTH, Water4560Timeline.HEIGHT) else null
                    val overlayFailed = key.water != null && base != null && water == null
                    ui.post {
                        busy = false
                        if (disposed || token != generation) {
                            base?.recycle()
                            water?.recycle()
                        } else if (base != null && !overlayFailed) {
                            // Publish both layers atomically; an overlay can
                            // never be combined with a baked-water frame.
                            frame = DecodedFrame(base, water)
                            invalidate()
                        } else {
                            base?.recycle()
                            water?.recycle()
                            if (overlayFailed) {
                                Log.w("RysminogScene", "Water4560 unavailable; use original composite only")
                                waterReady = false
                                frame = null
                                generation++
                            } else {
                                // Quarantine only the failed clip.
                                availableClips.remove(RysminogTimeline.clipName(key.base))
                            }
                            requested = null
                            renderScene(scene, portraitFinal)
                            invalidate()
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

    fun renderScene(scene: SceneSnapshot, portraitFinal: Boolean = false) {
        val phaseChanged = this.scene.phase != scene.phase ||
            this.scene.distanceMilli != scene.distanceMilli || this.portraitFinal != portraitFinal
        this.scene = scene
        this.portraitFinal = portraitFinal
        val key = if (portraitFinal && scene.phase == ScenePhase.ESSENCE_ABSORPTION) null
            else Water4560Timeline.select(scene, availableClips, waterReady)
        val transition = RysminogTimeline.transition(desiredKey?.base, key?.base)
        val waterBoundary = (desiredKey?.water != null) != (key?.water != null)
        if (transition != RysminogTimeline.ClipTransition.CONTINUE || waterBoundary) {
            generation++
            requested = null
            if (transition == RysminogTimeline.ClipTransition.CLEAR) frame = null
            // During a visible-to-visible transition the old frame is replaced
            // atomically in the UI callback after the new bitmap is decoded.
        }
        desiredKey = key
        if (phaseChanged || transition != RysminogTimeline.ClipTransition.CONTINUE || waterBoundary) invalidate()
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
        val image = frame?.base
        // Preserve the initial placement and common sprite pivot as the
        // purely virtual encounter distance changes; no per-frame resizing.
        val fit = min(width / 640f, height / 360f)
        val scale = fit * RysminogTimeline.sceneScale(scene.distanceMilli)
        val left = width / 2f - 320f * scale
        val top = height / 2f + 45f * fit * .45f - 225f * scale
        image?.let { canvas.drawBitmap(it, null, RectF(left, top, left + 640f * scale, top + 360f * scale), paint) }
        if (scene.phase == ScenePhase.WATER_SPIT && desiredKey?.water != null) {
            frame?.water?.let { water ->
                Water4560Timeline.placement(left, top, scale, width.toFloat(), height.toFloat())?.let { b ->
                    canvas.drawBitmap(water, null, RectF(b.left,b.top,b.left+b.width,b.top+b.height), paint)
                }
            }
        }
        val text = when (scene.phase) {
            ScenePhase.ESSENCE_IDLE -> "Плазма: коснитесь центра"
            ScenePhase.ESSENCE_ABSORPTION -> "Поглощение"
            ScenePhase.DEMATERIALIZATION -> if (image == null) "Дематериализация" else null
            ScenePhase.ESSENCE_TRANSITION -> if (image == null) "Переход в плазму" else null
            ScenePhase.HIT -> if ("03_hit" !in availableClips) "Изменение здоровья" else null
            ScenePhase.SHIELD_HIT -> if ("10_shield_hit" !in availableClips) "Изменение щита" else null
            ScenePhase.SHIELD_BREAK -> if ("11_shield_break" !in availableClips) "Разрушение щита" else null
            ScenePhase.SPAWN -> if ("09_spawn" !in availableClips) "Ресурс появления недоступен" else null
            ScenePhase.CRAWL -> if ("01_crawl" !in availableClips) "Ресурс персонажа недоступен" else null
            ScenePhase.WATER_SPIT -> if ("02_water_spit" !in availableClips) "Виртуальное действие" else null
            ScenePhase.MELEE_ATTACK -> if ("12_melee_attack" !in availableClips) "Виртуальное действие" else null
            ScenePhase.EXILE_EXIT -> if ("09_spawn" !in availableClips) "Ресурс портала недоступен" else null
            else -> null
        } ?: if (image == null && desiredKey != null) "Загрузка изображения" else null
        text?.let {
            captionPaint.textSize = (width * .038f).coerceAtLeast(12f)
            canvas.drawText(it, width / 2f, height * .64f, captionPaint)
        }
    }
}
