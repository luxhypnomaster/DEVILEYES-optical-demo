package io.github.devileyes.opticaldemo

import io.github.devileyes.opticaldemo.game.*
import org.junit.Assert.*
import org.junit.Test

class PresentationSyncTest {
    private fun frame(world: GameWorld = GameWorld(), phase: ScenePhase = ScenePhase.WAITING,
                      damage: Long = 0, effects: List<HudReadout.Effect> = emptyList()) =
        PresentationFrame(world, SceneSnapshot(phase, 0), effects, damage)

    @Test fun repeatedDrawAndHiddenTransitionAreSilent() {
        val a = frame()
        val b = frame(a.world.spawn("test"), ScenePhase.SPAWN)
        assertEquals(listOf("creature_spawned"), PresentationSync.plan(a, b).sounds)
        assertEquals(PresentationSync.Plan(), PresentationSync.plan(b, b))
        assertEquals(PresentationSync.Plan(), PresentationSync.plan(a, b, visible = false))
        assertEquals(PresentationSync.Plan(), PresentationSync.plan(a, b,
            PresentationAction.Formula(SpellId.FLOW), visible = false))
    }

    @Test fun paymentAndFormulaAreOneBatchWithoutLosingThresholdEdges() {
        val a = frame()
        val paid = frame(a.world.copy(player = a.world.player.copy(manaHalf = Pool(0, 56))))
        val b = paid.copy(playerEffects = HudReadout.effects(listOf(ActiveEffectStatus(SpellId.FLOW, 30000))))
        val plan = PresentationSync.plan(a, b, PresentationAction.Formula(SpellId.FLOW), paid)
        assertEquals(listOf("mana_depleted", "spell_cast"), plan.sounds)
        assertEquals(InterfaceEvent.PUZZLE_COMPLETE, plan.feedback)
        assertEquals(ResourceCue.MANA_EFFECT, plan.cue)
        assertEquals(30L, b.hud.playerEffects.single().seconds)
        assertEquals(PresentationSync.Plan(), PresentationSync.plan(b, b))
    }

    @Test fun oneSoundPerIdWithinTransitionButLaterOperationsStillSound() {
        val world = GameWorld().spawn("test")
        val a = frame(world.copy(player = world.player.copy(shield = Pool(5, 10))))
        val paid = frame(a.world.copy(player = a.world.player.copy(shield = Pool(4, 10))))
        val b = frame(paid.world.copy(player = paid.world.player.copy(shield = Pool(3, 10))))
        val plan = PresentationSync.plan(a, b, afterPayment = paid)
        assertEquals(listOf("damage_shield"), plan.sounds)
        assertEquals(listOf("damage_shield"), PresentationSync.plan(paid, b).sounds)
    }

    @Test fun phaseEdgesAndDamageFeedbackUseCommittedSnapshot() {
        val a = frame(GameWorld().spawn("test"), ScenePhase.EXILE_EXIT)
        val b = a.copy(scene = SceneSnapshot(ScenePhase.EXILED, 3000))
        val c = b.copy(scene = SceneSnapshot(ScenePhase.SPAWN, 0))
        assertEquals(listOf("creature_despawned"), PresentationSync.plan(a, b).sounds)
        assertEquals(listOf("creature_spawned"), PresentationSync.plan(b, c).sounds)
        assertEquals(PresentationSync.Plan(), PresentationSync.plan(b, b))
        val hit = c.copy(world = c.world.copy(player = c.world.player.copy(health = Pool(19, 20))),
            damageEvents = 1)
        val plan = PresentationSync.plan(c, hit)
        assertTrue(plan.playerDamage)
        assertEquals(ResourceCue.HEALTH_LOSS, plan.cue)
        assertEquals(listOf("damage_hp"), plan.sounds)
        assertFalse(PresentationSync.plan(hit, hit).playerDamage)
    }

    @Test fun collectionAndInterruptedFormulaDoNotReplayOnRedraw() {
        val a = frame()
        val b = a.copy(scene = SceneSnapshot(ScenePhase.ESSENCE_ABSORPTION, 0))
        assertEquals(listOf("plasma_absorption"), PresentationSync.plan(a, b, PresentationAction.Collection).sounds)
        assertEquals(InterfaceEvent.COLLECTION, PresentationSync.plan(a, b, PresentationAction.Collection).feedback)
        assertEquals(listOf("spell_interrupted"), PresentationSync.plan(a, a, PresentationAction.Formula(null)).sounds)
        assertEquals(PresentationSync.Plan(), PresentationSync.plan(b, b))
    }
}
