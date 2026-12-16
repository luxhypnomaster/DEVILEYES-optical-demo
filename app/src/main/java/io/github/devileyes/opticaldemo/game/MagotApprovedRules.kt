package io.github.devileyes.opticaldemo.game

/** S-M-MAGOT-001 REQ-001/004/007: approved, isolated fictional game model.
 * Live scheduling, rewards, and persistence are deliberately not activated
 * until the remaining OPEN rules are agreed. */
enum class CreatureKind {
    RYSMINOG, MAGOT;
    fun fullResources(): Resources = when (this) {
        RYSMINOG -> RysminogBase.fullResources()
        MAGOT -> MagotBase.fullResources()
    }
}

object MagotBase {
    const val HEALTH = 40
    const val SHIELD = 24
    const val MANA_HALF = 400
    const val ACTION_MS = 5000L
    const val REGEN_HALF_PER_SECOND = 4
    const val FIREBALL_COST_HALF = 20
    const val FIREBALL_DAMAGE = 4
    const val BURN_MS = 4000L
    const val BURN_HP_PER_SECOND = 1
    const val SHIELD_COST_HALF = 10
    const val SHIELD_GAIN = 4
    const val LEECH_COST_HALF = 10
    const val LEECH_DURATION_MS = 30000L
    const val LEECH_HALF_PER_SECOND = 4
    fun fullResources() = Resources(Pool(HEALTH, HEALTH),
        Pool(MANA_HALF, MANA_HALF), Pool(SHIELD, SHIELD))
}

/** Caller owns and persists the cursor when that contract is approved.
 * Only call nextNewEncounter for a NEW encounter, never for exile return. */
data class EncounterRotation(val cursor: Int = 0) {
    init { require(cursor in 0..3) }
    data class Selection(val kind: CreatureKind, val next: EncounterRotation)
    fun nextNewEncounter(playerLevel: Int): Selection {
        require(playerLevel >= 1)
        if (playerLevel < 4) return Selection(CreatureKind.RYSMINOG, this)
        return Selection(if (cursor == 0) CreatureKind.MAGOT else CreatureKind.RYSMINOG,
            EncounterRotation((cursor + 1) % 4))
    }
}

/** Counts committed actions only. No unapproved priority or trigger policy. */
data class MagotDefenseSeries(val attempts: Int = 0, val attacks: Int = 0) {
    init { require(attempts in 0..2 && attacks in 0..5) }
    val canAttempt: Boolean get() = attempts < 2
    fun committedShieldAttempt(): MagotDefenseSeries {
        require(canAttempt)
        return copy(attempts = attempts + 1, attacks = 0)
    }
    fun committedAttack(): MagotDefenseSeries {
        if (attempts == 0) return this
        return if (attacks + 1 >= 5) MagotDefenseSeries()
            else copy(attacks = attacks + 1)
    }
}
