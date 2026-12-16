package io.github.devileyes.opticaldemo.game

/** Presentation only: derives an optional tint from committed fictional resource changes. */
enum class ResourceCue(val rgb: Int, val durationMs: Long, val peakAlpha: Int, val priority: Int) {
    HEALTH_LOSS(0xB83C3C, 400, 48, 7),
    SHIELD_BROKEN(0xF5D99A, 600, 44, 6),
    SHIELD_LOSS(0xD6A74F, 300, 36, 5),
    HEALTH_GAIN(0xB9CC72, 1200, 34, 4),
    SHIELD_GAIN(0xD6A74F, 1000, 34, 3),
    HEALTH_LIMIT_GAIN(0xB9CC72, 1500, 32, 2),
    MANA_EFFECT(0x70B9D2, 800, 28, 1),
    PUZZLE_SUCCESS(0xEFD39B, 450, 28, 1)
}

object ResourceCues {
    /**
     * Called once by the future game-state renderer, after a committed transaction.
     * Ordinary mana regeneration does not generate a cue. No state mutation.
     */
    fun forChange(before: Resources, after: Resources, manaEffectActivated: Boolean = false): ResourceCue? =
        when {
            after.health.current < before.health.current -> ResourceCue.HEALTH_LOSS
            before.shield.current > 0 && after.shield.current == 0 -> ResourceCue.SHIELD_BROKEN
            after.shield.current < before.shield.current -> ResourceCue.SHIELD_LOSS
            after.health.current > before.health.current -> ResourceCue.HEALTH_GAIN
            after.shield.current > before.shield.current ||
                after.shield.maximum > before.shield.maximum -> ResourceCue.SHIELD_GAIN
            after.health.maximum > before.health.maximum -> ResourceCue.HEALTH_LIMIT_GAIN
            manaEffectActivated -> ResourceCue.MANA_EFFECT
            else -> null
        }
}

/** At most one visual cue, bounded opacity, no additive flashes. */
class CueEnvelope {
    private var cue: ResourceCue? = null
    private var started = 0L
    private var pausedAt: Long? = null
    fun pause(now: Long) {
        if (pausedAt == null) pausedAt = now
    }
    fun resume(now: Long) {
        val frozen = pausedAt ?: return
        started += (now - frozen).coerceAtLeast(0L)
        pausedAt = null
    }
    fun show(value: ResourceCue, now: Long) {
        if (pausedAt != null) return
        val active = sample(now)
        if (active != null && value.priority < active.first.priority) return
        if (active?.first == value) return
        cue = value
        started = now
    }
    fun clear() { cue = null }
    fun sample(now: Long): Pair<ResourceCue, Int>? {
        val current = cue ?: return null
        val elapsed = ((pausedAt ?: now) - started).coerceAtLeast(0)
        if (elapsed >= current.durationMs) { clear(); return null }
        val remaining = 1.0 - elapsed.toDouble() / current.durationMs
        return current to (current.peakAlpha * remaining * remaining).toInt().coerceIn(0, 48)
    }
}
