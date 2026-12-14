package io.github.devileyes.opticaldemo

import io.github.devileyes.opticaldemo.game.ScenePhase
import io.github.devileyes.opticaldemo.game.SceneSnapshot
import java.util.Locale

/** Pure presentation selection; never advances the virtual scene or its timers. */
object Water4560Timeline {
    const val FRAME_COUNT = 30
    const val FRAME_MS = 100L
    const val DURATION_MS = 3000L
    const val LAST_CLEAN_POSE = 12
    const val FIRST_VISIBLE = 13
    const val LAST_VISIBLE = 28
    const val WIDTH = 360
    const val HEIGHT = 640
    private const val SOURCE_X = 180f
    private const val SOURCE_Y = 198f
    private const val SPRITE_X = 313f
    private const val SPRITE_Y = 162f
    private const val REGISTRATION_SCALE = .95f

    data class Frame(val base: String, val water: String? = null)
    data class Bounds(val left: Float, val top: Float, val width: Float, val height: Float)

    fun framePath(index: Int): String =
        "wp04/water4560/v02/" + String.format(Locale.ROOT, "%03d.png", index)

    fun select(scene: SceneSnapshot, clips: Set<String>, ready: Boolean): Frame? {
        val existing = RysminogTimeline.availableFrame(scene, clips) ?: return null
        if (!ready || scene.phase != ScenePhase.WATER_SPIT ||
            RysminogTimeline.clipName(existing) != "02_water_spit") return Frame(existing)
        val index = (scene.elapsedMs.coerceAtLeast(0L) / FRAME_MS)
            .coerceAtMost((FRAME_COUNT - 1).toLong()).toInt()
        // The composite source contains water after frame 012. Keep the clean
        // preparation, then hold its last pose rather than double the water.
        val base = "wp04/frames/02_water_spit/" +
            String.format(Locale.ROOT, "%03d.png", minOf(index, LAST_CLEAN_POSE))
        val water = if (index in FIRST_VISIBLE..LAST_VISIBLE &&
            scene.elapsedMs < DURATION_MS) framePath(index) else null
        return Frame(base, water)
    }

    /** Uniform registration on the existing decorative sprite. Cap to the
     * actual viewport, not to the old 640x360 bitmap, so no artificial crop
     * line is introduced. Anchor is fixed even when a short viewport caps scale. */
    fun placement(spriteLeft: Float, spriteTop: Float, spriteScale: Float,
                  viewportWidth: Float, viewportHeight: Float): Bounds? {
        val x = spriteLeft + SPRITE_X * spriteScale
        val y = spriteTop + SPRITE_Y * spriteScale
        val scale = minOf(REGISTRATION_SCALE * spriteScale, x / SOURCE_X,
            (viewportWidth - x) / (WIDTH - SOURCE_X), y / SOURCE_Y,
            (viewportHeight - y) / (HEIGHT - SOURCE_Y))
        if (!scale.isFinite() || scale <= 0f) return null
        return Bounds(x - SOURCE_X * scale, y - SOURCE_Y * scale,
            WIDTH * scale, HEIGHT * scale)
    }
}
