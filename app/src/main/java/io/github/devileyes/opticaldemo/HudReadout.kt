package io.github.devileyes.opticaldemo

import io.github.devileyes.opticaldemo.game.ActiveEffectStatus
import io.github.devileyes.opticaldemo.game.Pool
import io.github.devileyes.opticaldemo.game.Resources
import io.github.devileyes.opticaldemo.game.SpellCatalog
import io.github.devileyes.opticaldemo.game.SpellId
import kotlin.math.roundToInt

/** Pure readout of already committed fictional resources and effects. */
object HudReadout {
    data class Effect(val id: SpellId, val name: String, val sign: String, val seconds: Long)
    fun filledPixels(pool: Pool?, width: Int): Int =
        if (pool == null || pool.maximum == 0 || width <= 0) 0
        else (width * (pool.current.toDouble() / pool.maximum)).roundToInt().coerceIn(0, width)

    fun pools(values: Resources?) = listOf(values?.health, values?.shield, values?.manaHalf)

    fun effects(values: List<ActiveEffectStatus>): List<Effect> =
        values.filter { it.remainingMillis > 0L }.map {
            val name = SpellCatalog.definitions.first { definition -> definition.id == it.spellId }.displayName
            val sign = when (it.spellId) {
                SpellId.FLOW, SpellId.CARRION_EATER -> "+"
                SpellId.CURSE, SpellId.LEECH -> "−"
                else -> "·"
            }
            val seconds = it.remainingMillis / 1000L + if (it.remainingMillis % 1000L == 0L) 0L else 1L
            Effect(it.spellId, name, sign, seconds)
        }
}
