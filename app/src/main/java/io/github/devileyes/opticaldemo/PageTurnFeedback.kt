package io.github.devileyes.opticaldemo

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.provider.Settings

/** Local UI sound. Respect the platform sound-effects setting and volume. */
class PageTurnFeedback(private val context: Context) {
    private val pool = SoundPool.Builder()
        .setMaxStreams(1)
        .setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build())
        .build()
    private var loadedId = 0
    private var soundId = 0
    private var streamId = 0
    private var disposed = false

    init {
        pool.setOnLoadCompleteListener { _, id, status ->
            if (!disposed && status == 0) loadedId = id
        }
        soundId = pool.load(context, R.raw.page_turn, 1)
    }

    fun play(gain: Float = 1f) {
        if (disposed || soundId == 0 || loadedId != soundId || gain <= 0f) return
        if (Settings.System.getInt(context.contentResolver,
                Settings.System.SOUND_EFFECTS_ENABLED, 1) == 0) return
        stop()
        val volume = .65f * gain.coerceIn(0f, 1f)
        streamId = pool.play(soundId, volume, volume, 1, 0, 1f)
    }

    fun stop() {
        if (!disposed && streamId != 0) pool.stop(streamId)
        streamId = 0
    }

    fun dispose() {
        if (disposed) return
        stop()
        disposed = true
        pool.setOnLoadCompleteListener(null)
        pool.release()
    }
}
