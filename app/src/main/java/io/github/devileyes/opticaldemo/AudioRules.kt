package io.github.devileyes.opticaldemo

import io.github.devileyes.opticaldemo.game.GameWorld
import io.github.devileyes.opticaldemo.game.Pool
import io.github.devileyes.opticaldemo.game.ScenePhase
import io.github.devileyes.opticaldemo.game.SpellId

/** Presentation-only rules. No callbacks into the game model or game clock. */
enum class MusicContext { MENU, ARCANE, COMBAT, ALTAR }

object AudioRules {
    const val CONTEXT_DELAY_MS = 2000L
    const val CROSSFADE_MS = 2000L
    const val DEFAULT_MUSIC_PERCENT = 40
    val approvedDuckIds = setOf("shield_break_player", "shield_break_enemy",
        "mana_depleted", "health_critical", "item_dropped", "astral_attack",
        "duel_request", "creature_summoned")

    fun context(gameVisible: Boolean, phase: ScenePhase): MusicContext = if (!gameVisible)
        MusicContext.MENU else when (phase) {
        ScenePhase.WAITING, ScenePhase.EXILE_EXIT, ScenePhase.EXILED, ScenePhase.DEFEATED,
        ScenePhase.DEMATERIALIZATION, ScenePhase.ESSENCE_TRANSITION, ScenePhase.ESSENCE_IDLE,
        ScenePhase.ESSENCE_ABSORPTION -> MusicContext.ARCANE
        else -> MusicContext.COMBAT
    }

    fun progress(now: Long, start: Long, duration: Long): Float =
        if (duration <= 0L) 1f else ((now - start).toDouble() / duration).coerceIn(0.0, 1.0).toFloat()

    fun eligibleVariants(variants: List<String>, last: String?): List<String> =
        variants.distinct().let { all -> if (all.size > 1) all.filter { it != last } else all }

    private fun critical(p: Pool): Boolean =
        p.maximum > 0 && p.current.toLong() * 100L < p.maximum.toLong() * 15L

    fun events(before: GameWorld, after: GameWorld): List<String> {
        val result = linkedSetOf<String>()
        val a = before.player
        val b = after.player
        if (a.manaHalf.current > 0 && b.manaHalf.current == 0) result.add("mana_depleted")
        if (!critical(a.health) && critical(b.health)) result.add("health_critical")
        if (a.health.current > b.health.current) result.add("damage_hp")
        if (a.shield.current > 0 && b.shield.current == 0) result.add("shield_break_player")
        else if (a.shield.current > b.shield.current) result.add("damage_shield")
        val old = before.selected
        val next = after.selected
        if (old?.id != next?.id) {
            if (old != null) result.add("creature_despawned")
            if (next != null) result.add("creature_spawned")
        } else if (old != null && next != null) {
            val x = old.resources
            val y = next.resources
            if (x.shield.current > 0 && y.shield.current == 0) result.add("shield_break_enemy")
            else if (x.shield.current > y.shield.current) result.add("damage_shield")
            if (x.health.current > y.health.current) result.add("damage_hp")
        }
        return result.toList()
    }

    fun spellSound(id: SpellId, before: GameWorld, after: GameWorld): String = when {
        id == SpellId.HEALING && after.player.health.current > before.player.health.current -> "heal"
        (id == SpellId.MIRROR || id == SpellId.AEGIS) && after.player.shield != before.player.shield -> "shield_apply"
        id == SpellId.LEECH && after.selected?.activeEffects.orEmpty().any { it.spellId == SpellId.LEECH } -> "leech"
        else -> "spell_cast"
    }
}

data class DuckConfig(val factor: Float = .5f, val attackMs: Long = 150L, val releaseMs: Long = 600L) {
    init { require(factor in 0f..1f && attackMs >= 0L && releaseMs >= 0L) }
}

/** An interruption retargets from the actual current gain, never multiplies two ducks. */
class DuckEnvelope(private val config: DuckConfig = DuckConfig()) {
    private var startValue = 1f
    private var target = 1f
    private var at = 0L
    private var duration = 0L
    fun value(now: Long): Float = startValue + (target - startValue) * AudioRules.progress(now, at, duration)
    fun setDucked(active: Boolean, now: Long) {
        val next = if (active) config.factor else 1f
        if (next == target) return
        startValue = value(now)
        target = next
        at = now
        duration = if (active) config.attackMs else config.releaseMs
    }
    fun moving(now: Long): Boolean = duration > 0L && now - at < duration
    fun reset() { startValue = 1f; target = 1f; at = 0L; duration = 0L }
}
