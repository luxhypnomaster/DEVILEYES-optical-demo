package io.github.devileyes.opticaldemo

import io.github.devileyes.opticaldemo.game.GameWorld
import io.github.devileyes.opticaldemo.game.Resources
import io.github.devileyes.opticaldemo.game.ScenePhase
import io.github.devileyes.opticaldemo.game.SceneSnapshot
import io.github.devileyes.opticaldemo.game.SpellId
import io.github.devileyes.opticaldemo.game.ResourceCue
import io.github.devileyes.opticaldemo.game.ResourceCues

/** Immutable presentation input; the game session remains the only state owner. */
data class PresentationFrame(
    val world: GameWorld, val scene: SceneSnapshot,
    val playerEffects: List<HudReadout.Effect>, val damageEvents: Long
) {
    data class Hud(val player: Resources, val entityId: String?, val entity: Resources?,
                   val entityEffects: List<HudReadout.Effect>, val playerEffects: List<HudReadout.Effect>)
    val hud: Hud get() = Hud(world.player, world.selectedId, world.selected?.resources,
        HudReadout.effects(world.selected?.activeEffects.orEmpty()), playerEffects)
}

sealed class PresentationAction {
    object Update : PresentationAction()
    data class Formula(val spell: SpellId?) : PresentationAction()
    object Collection : PresentationAction()
}

object PresentationSync {
    data class Plan(val sounds: List<String> = emptyList(), val playerDamage: Boolean = false,
                    val feedback: InterfaceEvent? = null, val cue: ResourceCue? = null)

    /** One ordered, de-duplicated batch per committed operation. A new operation
     * may legitimately emit the same sound again; there is no time-based suppression.
     * Payment and formula application stay distinct model operations but share a batch.
     */
    fun plan(before: PresentationFrame, after: PresentationFrame,
             action: PresentationAction = PresentationAction.Update,
             afterPayment: PresentationFrame = before, visible: Boolean = true): Plan {
        if (!visible) return Plan()
        val sounds = linkedSetOf<String>()
        sounds.addAll(AudioRules.events(before.world, afterPayment.world))
        sounds.addAll(AudioRules.events(afterPayment.world, after.world))
        if (before.world.selectedId != null && before.world.selectedId == after.world.selectedId) {
            if (before.scene.phase != ScenePhase.EXILED && after.scene.phase == ScenePhase.EXILED)
                sounds.add("creature_despawned")
            else if (before.scene.phase == ScenePhase.EXILED && after.scene.phase == ScenePhase.SPAWN)
                sounds.add("creature_spawned")
        }
        val damage = after.damageEvents != before.damageEvents
        var feedback: InterfaceEvent? = null
        var cue = if (damage) ResourceCues.forChange(before.world.player, after.world.player) else null
        when (action) {
            PresentationAction.Update -> Unit
            is PresentationAction.Formula -> {
                val spell = action.spell
                if (spell == null) sounds.add("spell_interrupted")
                else {
                    sounds.add(AudioRules.spellSound(spell, afterPayment.world, after.world))
                    feedback = InterfaceEvent.PUZZLE_COMPLETE
                    cue = ResourceCues.forChange(afterPayment.world.player, after.world.player,
                        spell == SpellId.FLOW || spell == SpellId.LEECH) ?: ResourceCue.PUZZLE_SUCCESS
                }
            }
            PresentationAction.Collection -> {
                sounds.add("plasma_absorption")
                feedback = InterfaceEvent.COLLECTION
            }
        }
        return Plan(sounds.toList(), damage, feedback, cue)
    }
}
