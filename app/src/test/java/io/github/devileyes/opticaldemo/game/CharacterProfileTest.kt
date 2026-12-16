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
        val approved = mapOf(1 to 20L, 2 to 50L, 3 to 70L, 4 to 100L,
            5 to 130L, 6 to 162L, 7 to 196L, 8 to 232L, 9 to 270L,
            10 to 310L, 15 to 540L, 20 to 820L, 30 to 1530L,
            50 to 3550L, 100 to 12100L)
        approved.forEach { (l, expected) ->
            assertEquals("T($l)", expected, CharacterProfile.threshold(l))
        }
        for (l in 5..1000) assertEquals(30L + 2L * (l - 5),
            CharacterProfile.threshold(l) - CharacterProfile.threshold(l - 1))
        assertTrue(CharacterProfile.threshold(Int.MAX_VALUE) > 0L)
    }

    @Test fun allFourteenDirectionsInReferenceOrderAndOnlyFourSpend() {
        val ordered = DevelopmentDirection.values().toList()
        assertEquals(listOf("Здоровье","Щит","Прана","Реген. праны","Свет","Тьма","Жизнь","Смерть",
            "Огонь","Вода","Земля","Воздух","Эфир","Кровь"), ordered.map { it.label })
        assertEquals(4, ordered.count { it.enabled })
        assertEquals(listOf("+1", "+1", "+1", "+0,2/с"), ordered.take(4).map { it.incrementLabel })
        assertTrue(ordered.drop(4).all { it.incrementLabel == null })
        val p = CharacterProfile(level = 3, points = 4)
        for (d in ordered.drop(4)) assertNull(p.spend(d))
        var upgraded = p
        for (d in ordered.take(4)) upgraded = requireNotNull(upgraded.spend(d))
        assertEquals(0L, upgraded.points)
        assertEquals(21, upgraded.healthBase)
        assertEquals(11, upgraded.shieldBase)
        assertEquals(58, upgraded.manaBaseHalf)
        assertEquals(12L, upgraded.regenTenths)
        assertEquals("1,2", upgraded.regenLabel)
        assertNull(upgraded.spend(DevelopmentDirection.HEALTH))
    }

    @Test fun victoryCreditsExactlyOnceAndCarriesRemainderAcrossMultipleLevels() {
        val start = CharacterProfile().newSession()
        val p = start.awardVictory(start.sessionSerial, 1, 13)
        // 130 XP: 20 for L2, 50 for L3, remainder 60; four points.
        assertEquals(3, p.level)
        assertEquals(60L, p.xp)
        assertEquals(4L, p.points)
        assertEquals(p, p.awardVictory(p.sessionSerial, 1, 13))
        assertEquals(p, p.awardVictory(p.sessionSerial - 1, 2, 1))
        val next = p.newSession()
        assertEquals(p.xp, next.xp)
        assertEquals(p.points, next.points)
        assertEquals(next, next.awardVictory(p.sessionSerial, 2, 1))
        val nextVictory = next.awardVictory(next.sessionSerial, 1, 1)
        assertEquals(4, nextVictory.level)
        assertEquals(0L, nextVictory.xp)
        assertEquals(6L, nextVictory.points)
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
        assertEquals(8, s.world.player.manaHalf.current)
        assertEquals(21, s.world.player.health.current)
        assertEquals(1, s.world.player.shield.current)
    }

    @Test fun existingRankTenPreservesProfileAndUsesThreePranaPerSecond() {
        val old = CharacterProfile(level = 6, xp = 10, regenRank = 10)
        val restored = CharacterProfileCodec.decode(CharacterProfileCodec.encode(old))
        assertEquals(old, restored)
        assertEquals(30L, restored.regenTenths)
        assertEquals("3", restored.regenLabel)
        val session = VirtualSession(restored)
        session.setPlayerMana(Pool(0,56))
        session.advance(1000L, false)
        assertEquals(6, session.world.player.manaHalf.current)
        session.advance(1000L, true)
        assertEquals(6, session.world.player.manaHalf.current)
        assertEquals(old, session.profile)
    }

    @Test fun fractionalRegenerationIsIndependentOfFrameSizeAndPausesDuringCast() {
        val p = CharacterProfile(level = 2, points = 1, regenRank = 1)
        fun run(steps: List<Long>): VirtualSession = VirtualSession(p).apply {
            setPlayerMana(Pool(0,56))
            steps.forEach { advance(it, false) }
        }
        val single = run(listOf(2500L))
        val split = run(List(50) { 50L })
        assertEquals(6, single.world.player.manaHalf.current)
        assertEquals(single.world.player, split.world.player)
        val paused = run(listOf(200L))
        paused.advance(3000L, true)
        paused.advance(2300L, false)
        assertEquals(6, paused.world.player.manaHalf.current)
    }

    @Test fun existingVictoryEventAwardsBeforeCollectionAndRestoresOnLevelUp() {
        val initial = CharacterProfile(xp = 10).newSession()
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
