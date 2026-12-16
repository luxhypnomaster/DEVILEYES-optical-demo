package io.github.devileyes.opticaldemo

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import org.json.JSONObject
import kotlin.random.Random

private const val AUDIO_TAG = "DEVILEYES-Audio"

private data class Clip(val id: String, val path: String, val durationMs: Long)
private data class Cue(val variants: List<String>, val duck: Boolean)
private data class Catalog(
    val music: Map<MusicContext, List<Clip>>, val sfx: Map<String, Clip>, val cues: Map<String, Cue>
) {
    companion object {
        fun read(context: Context): Catalog {
            fun json(path: String) = context.assets.open(path).bufferedReader().use { JSONObject(it.readText()) }
            val manifest = json("audio/manifest.json")
            val eventRoot = json("audio/audio_events.json")
            require(manifest.getInt("schema_version") == 1 && eventRoot.getInt("schema_version") == 1)
            fun clips(key: String): Map<String, Clip> {
                val rows = manifest.getJSONArray(key)
                val result = linkedMapOf<String, Clip>()
                for (i in 0 until rows.length()) {
                    val row = rows.getJSONObject(i)
                    val path = row.getString("path")
                    require(path.startsWith("assets/audio/") && !path.contains(".."))
                    val clip = Clip(row.getString("id"), path.removePrefix("assets/"), row.getLong("duration_ms"))
                    require(clip.durationMs > 0 && result.put(clip.id, clip) == null)
                }
                return result
            }
            val tracks = clips("tracks")
            val sfx = clips("sfx")
            val contexts = manifest.getJSONObject("contexts")
            val music = MusicContext.entries.associateWith { key ->
                val ids = contexts.optJSONArray(key.name)
                if (ids == null) emptyList() else (0 until ids.length()).mapNotNull { tracks[ids.getString(it)] }
            }
            val events = eventRoot.getJSONObject("events")
            val cues = events.keys().asSequence().associateWith { key ->
                val row = events.getJSONObject(key)
                val variants = row.getJSONArray("variants")
                // The exact approved flags are a safety net against an invalid resource manifest.
                val duck = row.optBoolean("duckMusic", false) && key in AudioRules.approvedDuckIds
                Cue((0 until variants.length()).map { variants.getString(it) }.filter { it in sfx }, duck)
            }
            return Catalog(music, sfx, cues)
        }
    }
}

/**
 * Activity-owned local audio only. All control happens on the main looper;
 * decoding/prepare is asynchronous. Never changes virtual game state.
 */
class GameAudio(context: Context, private val stopPageSound: () -> Unit,
                duckConfig: DuckConfig = DuckConfig()) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("game_audio", Context.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private val manager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private val effectAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val catalog = runCatching { Catalog.read(app) }.getOrElse {
        Log.w(AUDIO_TAG, "Audio catalog unavailable", it)
        Catalog(emptyMap(), emptyMap(), emptyMap())
    }
    private val pool = SoundPool.Builder().setMaxStreams(8).setAudioAttributes(effectAttributes).build()
    private val loaded = mutableSetOf<Int>()
    private val samples = mutableMapOf<String, Int>()
    private val lastVariant = mutableMapOf<String, String>()
    private val random = Random(SystemClock.elapsedRealtime())
    private data class Stream(val id: Int, val end: Long, val duck: Boolean)
    private val streams = linkedMapOf<Int, Stream>()
    private val envelope = DuckEnvelope(duckConfig)
    private var foreground = false
    private var focus = false
    private var focusRequested = false
    private var closed = false
    private var desired = MusicContext.MENU
    private var due = 0L
    private var failedContext: MusicContext? = null
    private data class Position(val index: Int, val millis: Int)
    private val positions = mutableMapOf<MusicContext, Position>()
    private class Slot(val context: MusicContext, val index: Int, val clip: Clip, val player: MediaPlayer) {
        var ready = false
        var started = false
    }
    private var primary: Slot? = null
    private var incoming: Slot? = null
    private var fadeStart: Long? = null
    private val tick = Runnable { update() }
    private fun now() = SystemClock.elapsedRealtime()
    private val active: Boolean get() = foreground && focus && !closed
    val musicEnabled: Boolean get() = prefs.getBoolean("music_enabled", true)
    val musicPercent: Int get() = prefs.getInt("music_percent", AudioRules.DEFAULT_MUSIC_PERCENT).coerceIn(0, 100)
    // Until a user chooses SFX attenuation, unity leaves loudness to the system media volume.
    // This is not a new approved artistic SFX default.
    val sfxPercent: Int get() = prefs.getInt("sfx_percent", 100).coerceIn(0, 100)
    val sfxChosen: Boolean get() = prefs.contains("sfx_percent")
    private val listener = AudioManager.OnAudioFocusChangeListener { change ->
        handler.post {
            if (closed || !foreground || !focusRequested) return@post
            if (change == AudioManager.AUDIOFOCUS_GAIN) {
                focus = true
                failedContext = null
                due = now()
                update()
            } else if (change == AudioManager.AUDIOFOCUS_LOSS ||
                       change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ||
                       change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                focus = false
                silence()
                if (change == AudioManager.AUDIOFOCUS_LOSS) abandonFocus()
            }
        }
    }
    private val focusRequest: AudioFocusRequest? = if (Build.VERSION.SDK_INT >= 26)
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attributes)
            .setWillPauseWhenDucked(true).setAcceptsDelayedFocusGain(true)
            .setOnAudioFocusChangeListener(listener, handler).build()
        else null

    init {
        pool.setOnLoadCompleteListener { _, id, status ->
            if (!closed && status == 0) loaded.add(id)
            else if (!closed) Log.w(AUDIO_TAG, "SFX sample load failed: $id")
        }
        // Only groups linked to existing virtual events are loaded. Prospective IDs remain catalog-only.
        val used = setOf("shield_break_player", "shield_break_enemy", "mana_depleted", "health_critical",
            "damage_hp", "damage_shield", "spell_cast", "heal", "shield_apply", "leech",
            "spell_interrupted", "creature_spawned", "creature_despawned", "plasma_absorption")
        used.flatMap { catalog.cues[it]?.variants.orEmpty() }.distinct().forEach { id ->
            catalog.sfx[id]?.let { clip ->
                runCatching {
                    app.assets.openFd(clip.path).use { fd -> pool.load(fd, 1) }
                }.onSuccess { sample -> if (sample != 0) samples[id] = sample }
                    .onFailure { Log.w(AUDIO_TAG, "SFX unavailable: $id", it) }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun requestFocus() {
        if (focusRequested || closed || !foreground) return
        val result = runCatching {
            if (Build.VERSION.SDK_INT >= 26) manager.requestAudioFocus(requireNotNull(focusRequest))
            else manager.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }.getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        focusRequested = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED ||
            result == AudioManager.AUDIOFOCUS_REQUEST_DELAYED
        focus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    @Suppress("DEPRECATION")
    private fun abandonFocus() {
        if (!focusRequested) return
        focusRequested = false
        runCatching {
            if (Build.VERSION.SDK_INT >= 26) manager.abandonAudioFocusRequest(requireNotNull(focusRequest))
            else manager.abandonAudioFocus(listener)
        }
    }

    fun resume(context: MusicContext) {
        if (closed) return
        foreground = true
        desired = context
        due = now()
        failedContext = null
        requestFocus()
        update()
    }

    fun pause() {
        foreground = false
        focus = false
        silence()
        abandonFocus()
    }

    fun close() {
        if (closed) return
        pause()
        closed = true
        handler.removeCallbacks(tick)
        pool.setOnLoadCompleteListener(null)
        pool.release()
    }

    fun context(context: MusicContext) {
        if (closed || context == desired) return
        desired = context
        due = now() + AudioRules.CONTEXT_DELAY_MS
        failedContext = null
        cancelIncoming()
        if (primary?.let { !it.started && it.context != desired } == true) {
            primary?.let { release(it) }
            primary = null
        }
        update()
    }

    fun setMusicEnabled(value: Boolean) {
        prefs.edit().putBoolean("music_enabled", value).apply()
        if (!value) stopMusic() else {
            due = now()
            failedContext = null
            requestFocus()
        }
        update()
    }

    fun setMusicPercent(value: Int) {
        prefs.edit().putInt("music_percent", value.coerceIn(0, 100)).apply()
        update()
    }

    fun setSfxPercent(value: Int) {
        prefs.edit().putInt("sfx_percent", value.coerceIn(0, 100)).apply()
        if (sfxPercent == 0) { stopEffects(); stopPageSound() }
        else streams.keys.forEach { pool.setVolume(it, sfxPercent / 100f, sfxPercent / 100f) }
        update()
    }

    fun pageGain(): Float = if (active) sfxPercent / 100f else 0f

    fun event(id: String) {
        if (!active || sfxPercent == 0) return
        val cue = catalog.cues[id] ?: run { Log.w(AUDIO_TAG, "Unknown SFX: $id"); return }
        val available = cue.variants.filter { samples[it]?.let(loaded::contains) == true }
        val choices = AudioRules.eligibleVariants(available, lastVariant[id])
        if (choices.isEmpty()) { Log.w(AUDIO_TAG, "No ready SFX for $id"); return }
        val clip = catalog.sfx.getValue(choices.random(random))
        val at = now()
        prune(at)
        if (streams.size >= 8) streams.keys.firstOrNull()?.let { pool.stop(it); streams.remove(it) }
        val gain = sfxPercent / 100f
        val stream = runCatching { pool.play(samples.getValue(clip.id), gain, gain, 1, 0, 1f) }.getOrDefault(0)
        if (stream == 0) { Log.w(AUDIO_TAG, "SFX play rejected: $id"); return }
        lastVariant[id] = clip.id
        streams[stream] = Stream(stream, at + clip.durationMs, cue.duck)
        Log.d(AUDIO_TAG, "SFX start event=$id clip=${clip.id} stream=$stream at=$at duck=${cue.duck}")
        update()
    }

    private fun prune(at: Long) {
        val it = streams.values.iterator()
        while (it.hasNext()) if (it.next().end <= at) it.remove()
    }

    private fun stopEffects() {
        streams.keys.forEach { pool.stop(it) }
        streams.clear()
    }

    private fun silence() {
        handler.removeCallbacks(tick)
        stopMusic()
        stopEffects()
        stopPageSound()
        envelope.reset()
    }

    private fun stopMusic() {
        cancelIncoming()
        primary?.let { release(it) }
        primary = null
        fadeStart = null
    }

    private fun cancelIncoming() {
        incoming?.let { release(it) }
        incoming = null
        fadeStart = null
    }

    private fun release(slot: Slot, remember: Boolean = true) {
        if (remember && slot.started) runCatching {
            positions[slot.context] = Position(slot.index, slot.player.currentPosition)
        }
        runCatching { slot.player.release() }
    }

    private fun owned(slot: Slot) = primary === slot || incoming === slot

    private fun fail(slot: Slot, reason: String) {
        if (!owned(slot)) return
        failedContext = slot.context
        if (primary === slot) {
            primary = incoming?.takeIf { it.started }
            if (primary == null) incoming?.let { release(it) }
            incoming = null
        } else if (incoming === slot) incoming = null
        fadeStart = null
        release(slot)
        Log.w(AUDIO_TAG, reason)
        update()
    }

    private fun prepare(context: MusicContext, secondary: Boolean) {
        val list = catalog.music[context].orEmpty()
        if (list.isEmpty()) { failedContext = context; Log.w(AUDIO_TAG, "No track for $context"); return }
        val pos = positions[context] ?: Position(0, 0)
        val index = pos.index.coerceIn(0, list.lastIndex)
        val clip = list[index]
        val player = runCatching { MediaPlayer() }.getOrElse {
            failedContext = context
            Log.w(AUDIO_TAG, "Cannot allocate music player", it)
            return
        }
        val slot = Slot(context, index, clip, player)
        if (secondary) incoming = slot else primary = slot
        try {
            player.setAudioAttributes(attributes)
            player.setVolume(0f, 0f)
            app.assets.openFd(clip.path).use { player.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            player.setOnErrorListener { _, what, extra ->
                fail(slot, "Music error $what/$extra: ${clip.id}"); true
            }
            player.setOnCompletionListener {
                if (owned(slot)) {
                    positions[context] = Position((index + 1) % list.size, 0)
                    if (primary === slot) {
                        primary = incoming?.takeIf { it.started }
                        if (primary == null) incoming?.let { release(it) }
                        incoming = null
                    } else incoming = null
                    fadeStart = null
                    release(slot, false)
                    if (desired == context) due = now()
                    update()
                }
            }
            player.setOnPreparedListener {
                if (owned(slot)) {
                    val seek = pos.millis.coerceIn(0, (player.duration - 1).coerceAtLeast(0))
                    if (seek > 0) {
                        player.setOnSeekCompleteListener {
                            if (owned(slot)) { slot.ready = true; update() }
                        }
                        runCatching { player.seekTo(seek) }.onFailure { fail(slot, "Music seek failed: ${clip.id}") }
                    } else { slot.ready = true; update() }
                }
            }
            player.prepareAsync()
        } catch (e: Exception) { fail(slot, "Music unavailable: ${clip.id}: ${e.message}") }
    }

    private fun start(slot: Slot): Boolean {
        if (!slot.ready || slot.started || !owned(slot)) return false
        return runCatching {
            slot.player.start()
            slot.started = true
            Log.d(AUDIO_TAG, "Music start context=${slot.context} clip=${slot.clip.id} at=${now()} position=${slot.player.currentPosition}")
            true
        }.getOrElse { fail(slot, "Music start failed: ${slot.clip.id}"); false }
    }

    private fun volume(slot: Slot?, gain: Float) {
        if (slot?.ready == true) runCatching { slot.player.setVolume(gain.coerceIn(0f, 1f), gain.coerceIn(0f, 1f)) }
    }

    private fun update() {
        handler.removeCallbacks(tick)
        if (!active) return
        val at = now()
        prune(at)
        envelope.setDucked(streams.values.any { it.duck }, at)
        val gain = musicPercent / 100f * envelope.value(at)
        if (musicEnabled) {
            if (primary == null && at >= due && failedContext != desired) prepare(desired, false)
            primary?.let { slot ->
                if (slot.context == desired && slot.ready && !slot.started && at >= due) {
                    volume(slot, gain)
                    start(slot)
                }
            }
            if (primary?.started == true && primary?.context != desired && incoming == null &&
                failedContext != desired) prepare(desired, true)
            incoming?.let { slot ->
                if (slot.ready && !slot.started && at >= due) {
                    volume(slot, 0f)
                    if (start(slot)) {
                        fadeStart = now()
                        Log.d(AUDIO_TAG, "Crossfade start at=$fadeStart")
                    }
                }
            }
            val fade = fadeStart
            if (fade != null && incoming?.started == true) {
                val f = AudioRules.progress(at, fade, AudioRules.CROSSFADE_MS)
                volume(primary, gain * (1f - f))
                volume(incoming, gain * f)
                if (f >= 1f) {
                    primary?.let { release(it) }
                    primary = incoming
                    incoming = null
                    fadeStart = null
                    Log.d(AUDIO_TAG, "Crossfade complete at=$at")
                }
            } else volume(primary, gain)
        }
        val waiting = musicEnabled && at < due && (primary?.context != desired || primary?.started != true)
        val next = when {
            fadeStart != null || envelope.moving(at) -> 25L
            waiting -> (due - at).coerceAtLeast(1L)
            streams.isNotEmpty() -> (streams.values.minOf { it.end } - at).coerceAtLeast(1L)
            else -> null
        }
        // Wake at the earlier of a transition and the next SFX end.
        val streamWake = streams.values.minOfOrNull { (it.end - at).coerceAtLeast(1L) }
        val wake = listOfNotNull(next, streamWake).minOrNull()
        if (wake != null) handler.postDelayed(tick, wake)
    }
}
