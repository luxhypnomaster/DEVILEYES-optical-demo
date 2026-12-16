package io.github.devileyes.opticaldemo

import io.github.devileyes.opticaldemo.game.GameWorld
import io.github.devileyes.opticaldemo.game.Pool
import io.github.devileyes.opticaldemo.game.ScenePhase
import org.junit.Assert.*
import org.junit.Test

class AudioRulesTest {
    @Test fun crossfadeAndContextDelay() {
        assertEquals(2000L, AudioRules.CONTEXT_DELAY_MS)
        assertEquals(0f, AudioRules.progress(1999L, 2000L, AudioRules.CROSSFADE_MS), .0001f)
        assertEquals(.5f, AudioRules.progress(3000L, 2000L, AudioRules.CROSSFADE_MS), .0001f)
        assertEquals(1f, AudioRules.progress(4000L, 2000L, AudioRules.CROSSFADE_MS), .0001f)
        assertEquals(MusicContext.MENU, AudioRules.context(false, ScenePhase.SPAWN))
        assertEquals(MusicContext.ARCANE, AudioRules.context(true, ScenePhase.WAITING))
        assertEquals(MusicContext.COMBAT, AudioRules.context(true, ScenePhase.CRAWL))
        assertEquals(MusicContext.ARCANE, AudioRules.context(true, ScenePhase.ESSENCE_IDLE))
    }

    @Test fun approvedDuckListAndNonStackingEnvelope() {
        assertEquals(setOf("shield_break_player", "shield_break_enemy", "mana_depleted",
            "health_critical", "item_dropped", "astral_attack", "duel_request", "creature_summoned"),
            AudioRules.approvedDuckIds)
        assertFalse("spell_interrupted" in AudioRules.approvedDuckIds)
        assertFalse("message_received" in AudioRules.approvedDuckIds)
        val envelope = DuckEnvelope()
        envelope.setDucked(true, 0)
        assertEquals(.75f, envelope.value(75), .0001f)
        envelope.setDucked(true, 75)
        assertEquals(.5f, envelope.value(150), .0001f)
        assertEquals(.2f, .4f * envelope.value(150), .0001f)
        envelope.setDucked(false, 500)
        assertEquals(.75f, envelope.value(800), .0001f)
        envelope.setDucked(true, 800)
        assertEquals(.75f, envelope.value(800), .0001f)
        assertEquals(.5f, envelope.value(950), .0001f)
        envelope.setDucked(false, 950)
        assertEquals(1f, envelope.value(1550), .0001f)
    }

    @Test fun thresholdsUseEdgesAndExactFifteenPercent() {
        val base = GameWorld()
        val fifteen = base.copy(player = base.player.copy(health = Pool(3, 20)))
        val below = fifteen.copy(player = fifteen.player.copy(health = Pool(2, 20), manaHalf = Pool(0, 56)))
        assertFalse("health_critical" in AudioRules.events(base, fifteen))
        assertTrue("health_critical" in AudioRules.events(fifteen, below))
        assertTrue("mana_depleted" in AudioRules.events(fifteen, below))
        assertTrue(AudioRules.events(below, below).isEmpty())
        assertTrue("health_critical" in AudioRules.events(fifteen, below))
    }

    @Test fun spawnIsNotSummonAndShieldBreakIsOneShot() {
        val base = GameWorld()
        val spawned = base.spawn("virtual-test")
        assertEquals(listOf("creature_spawned"), AudioRules.events(base, spawned))
        assertEquals(listOf("creature_despawned"), AudioRules.events(spawned, base))
        val c = spawned.selected!!
        val broken = spawned.replace(c.copy(resources = c.resources.copy(shield = Pool(0, 10))))
        assertEquals(listOf("shield_break_enemy"), AudioRules.events(spawned, broken))
        assertTrue(AudioRules.events(broken, broken).isEmpty())
    }

    @Test fun variantsNeverImmediatelyRepeatWhenAlternativeIsReady() {
        assertEquals(listOf("b"), AudioRules.eligibleVariants(listOf("a", "b"), "a"))
        assertEquals(listOf("a"), AudioRules.eligibleVariants(listOf("a"), "a"))
        assertTrue(AudioRules.eligibleVariants(emptyList(), null).isEmpty())
    }
}
