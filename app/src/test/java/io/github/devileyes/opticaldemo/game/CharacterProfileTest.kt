package io.github.devileyes.opticaldemo.game

import org.junit.Assert.*
import org.junit.Test

class CharacterProfileTest {
    @Test fun initialProfileAndApprovedThresholds() {
        val p = CharacterProfile()
        assertEquals(1, p.level)
        assertEquals(0L, p.xp)
        assertEquals(0L, p.points)
        assertEquals(GameWorld().player, p.initialResources())
        assertEquals(30L, CharacterProfile.threshold(1))
        assertEquals(270L, CharacterProfile.threshold(5))
        assertEquals(440L, CharacterProfile.threshold(6))
        assertEquals(2340L, CharacterProfile.threshold(20))
        assertEquals(11880L, CharacterProfile.threshold(50))
        assertEquals(43780L, CharacterProfile.threshold(100))
    }

    @Test fun allFourteenDirectionsInReferenceOrderAndOnlyFourSpend() {
        val ordered = DevelopmentDirection.values().toList()
        assertEquals(listOf("Здоровье","Щит","Прана","Реген. праны","Свет","Тьма","Жизнь","Смерть",
            "Огонь","Вода","Земля","Воздух","Эфир","Кровь"), ordered.map { it.label })
        assertEquals(4, ordered.count { it.enabled })
        val p = CharacterProfile(level = 3, points = 4)
        for (d in ordered.drop(4)) assertNull(p.spend(d))
        var upgraded = p
        for (d in ordered.take(4)) upgraded = requireNotNull(upgraded.spend(d))
        assertEquals(0L, upgraded.points)
        assertEquals(21, upgraded.healthBase)
        assertEquals(11, upgraded.shieldBase)
        assertEquals(58, upgraded.manaBaseHalf)
        assertEquals(3, upgraded.regenHalf)
        assertNull(upgraded.spend(DevelopmentDirection.HEALTH))
    }

    @Test fun victoryCreditsExactlyOnceAndCarriesRemainderAcrossMultipleLevels() {
        val start = CharacterProfile().newSession()
        val p = start.awardVictory(start.sessionSerial, 1, 13)
        // 130 XP: 30 for L2, 90 for L3, remainder 10; four points.
        assertEquals(3, p.level)
        assertEquals(10L, p.xp)
        assertEquals(4L, p.points)
        assertEquals(p, p.awardVictory(p.sessionSerial, 1, 13))
        assertEquals(p, p.awardVictory(p.sessionSerial - 1, 2, 1))
        val next = p.newSession()
        assertEquals(p.xp, next.xp)
        assertEquals(p.points, next.points)
        assertEquals(next, next.awardVictory(p.sessionSerial, 2, 1))
        assertEquals(20L, next.awardVictory(next.sessionSerial, 1, 1).xp)
    }

    @Test fun encodingRoundTripPreservesAllFieldsAndRejectsBadData() {
        val p = CharacterProfile(level = 4, xp = 5, points = 2,
            healthRank = 1, shieldRank = 1, manaRank = 1, regenRank = 1,
            sessionSerial = 7, rewardedEpisode = 8)
        assertEquals(p, CharacterProfileCodec.decode(CharacterProfileCodec.encode(p)))
        assertTrue(runCatching { CharacterProfileCodec.decode("999|1|0|0|0|0|0|0|0|0") }.isFailure)
        assertTrue(runCatching { CharacterProfileCodec.decode("1|1|0|4|0|0|0|0|0|0") }.isFailure)
        assertTrue(runCatching { CharacterProfileCodec.decode("1|broken") }.isFailure)
    }

    @Test fun allocateInPausedSessionPreservesTemporaryBonusesAndCastRules() {
        val p = CharacterProfile(level = 3, points = 4)
        val writes = mutableListOf<CharacterProfile>()
        val s = VirtualSession(p) { writes.add(it) }
        s.apply(SpellId.HERO)
        s.apply(SpellId.AEGIS)
        s.setPlayerMana(Pool(0, 56))
        s.pause()
        assertTrue(s.allocate(DevelopmentDirection.HEALTH))
        assertTrue(s.allocate(DevelopmentDirection.SHIELD))
        assertTrue(s.allocate(DevelopmentDirection.MANA))
        assertTrue(s.allocate(DevelopmentDirection.REGEN))
        assertFalse(s.allocate(DevelopmentDirection.LIGHT))
        assertEquals(Pool(21, 26), s.world.player.health)
        assertEquals(Pool(1, 16), s.world.player.shield)
        assertEquals(Pool(2, 58), s.world.player.manaHalf)
        assertEquals(4, writes.size)
        s.advance(10000L, false)
        assertEquals(2, s.world.player.manaHalf.current)
        s.resume()
        s.advance(1000L, true)
        assertEquals(2, s.world.player.manaHalf.current)
        s.apply(SpellId.FLOW)
        s.advance(1000L, true)
        assertEquals(4, s.world.player.manaHalf.current)
        s.advance(1000L, false)
        assertEquals(9, s.world.player.manaHalf.current)
        assertEquals(21, s.world.player.health.current)
        assertEquals(1, s.world.player.shield.current)
    }

    @Test fun existingVictoryEventAwardsBeforeCollectionAndRestoresOnLevelUp() {
        val initial = CharacterProfile(xp = 20).newSession()
        val writes = mutableListOf<CharacterProfile>()
        val s = VirtualSession(initial) { writes.add(it) }
        s.advance(7000L, false)
        s.apply(SpellId.AEGIS)
        s.apply(SpellId.HERO)
        s.setPlayerMana(Pool(0, 56))
        repeat(2) { s.apply(SpellId.EVIL_EYE) }
        repeat(2) { s.apply(SpellId.SACRIFICE) }
        assertEquals(2, s.profile.level)
        assertEquals(0L, s.profile.xp)
        assertEquals(2L, s.profile.points)
        assertEquals(1, writes.size)
        assertEquals(Pool(25, 25), s.world.player.health)
        assertEquals(Pool(15, 15), s.world.player.shield)
        assertEquals(Pool(56, 56), s.world.player.manaHalf)
        s.advance(6000L, true)
        assertTrue(s.tryAbsorb())
        assertFalse(s.tryAbsorb())
        assertEquals(1, writes.size)
        val fresh = VirtualSession(s.profile.newSession())
        assertEquals(2L, fresh.profile.points)
        assertEquals(GameWorld().player, fresh.world.player)
    }
}
