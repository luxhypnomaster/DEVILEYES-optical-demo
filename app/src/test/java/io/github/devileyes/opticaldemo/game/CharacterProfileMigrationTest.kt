package io.github.devileyes.opticaldemo.game

import java.math.BigInteger
import org.junit.Assert.*
import org.junit.Test

class CharacterProfileMigrationTest {
    private fun awardXp(xp: Int): CharacterProfile {
        // Real victories award multiples of 10. A valid partial-level
        // starting balance lets boundary tests cover arbitrary integral XP.
        val start = CharacterProfile(xp = (xp % 10).toLong()).newSession()
        return if (xp < 10) start else
            start.awardVictory(start.sessionSerial, 1, xp / 10)
    }

    @Test fun section16BoundariesAndMultipleLevels() {
        val cases = listOf(
            Triple(20,2,0L), Triple(70,3,0L), Triple(140,4,0L),
            Triple(240,5,0L), Triple(369,5,129L), Triple(370,6,0L),
            Triple(532,7,0L), Triple(540,7,8L), Triple(728,8,0L),
            Triple(960,9,0L), Triple(1230,10,0L), Triple(1540,11,0L))
        for ((xp, level, remainder) in cases) {
            val p = awardXp(xp)
            assertEquals("level for XP $xp", level, p.level)
            assertEquals("remainder for XP $xp", remainder, p.xp)
            assertEquals(2L * (level - 1), p.points)
            assertEquals(p, p.awardVictory(p.sessionSerial,1,1))
            assertEquals(p, CharacterProfileCodec.decode(CharacterProfileCodec.encode(p)))
        }
        val s = CharacterProfile().newSession()
        val first = s.awardVictory(s.sessionSerial,1,1)
        assertEquals(1,first.level)
        assertEquals(10L,first.xp)
        val second = first.awardVictory(s.sessionSerial,2,1)
        assertEquals(2,second.level)
        assertEquals(0L,second.xp)
        assertEquals(2L,second.points)
    }

    @Test fun legacyMigrationPreservesRanksLifetimeExperienceAndRewardLedger() {
        // v16 L4 has already earned 30+90+150=270 XP, plus 100=370.
        val raw = "1|4|100|2|1|1|1|1|7|8"
        val p = CharacterProfileCodec.decode(raw)
        assertEquals(6,p.level)
        assertEquals(0L,p.xp)
        assertEquals(6L,p.points) // 2 existing + 2*2 new levels, not 10 again.
        assertEquals(listOf(1,1,1,1), DevelopmentDirection.values().take(4).map { p.rank(it) })
        assertEquals(7L,p.sessionSerial)
        assertEquals(8,p.rewardedEpisode)
        assertEquals(p,p.awardVictory(7,8,100))
        assertEquals(p,p.awardVictory(6,9,100))
        assertEquals(10L,p.awardVictory(7,9,1).xp)
        val migrated = CharacterProfileCodec.encode(p)
        assertTrue(migrated.startsWith("2|"))
        repeat(5) {
            assertEquals(p,CharacterProfileCodec.decode(migrated))
            assertEquals(migrated,CharacterProfileCodec.encode(CharacterProfileCodec.decode(raw)))
        }
    }

    @Test fun exactLegacyCurveAndNoLostExperienceAcrossLevels() {
        var oldTotal = BigInteger.ZERO
        var newTotal = BigInteger.ZERO
        for (level in 1..300) {
            val legacyThreshold = 10L * (2L*level-1L) * (3L+(level-1)/5L)
            assertEquals(legacyThreshold,CharacterProfileMigration.legacyThreshold(level))
            assertEquals(oldTotal,CharacterProfileMigration.legacyTotal(level))
            assertEquals(newTotal,CharacterProfileMigration.newTotal(level))
            for (xp in listOf(0L,legacyThreshold/2,legacyThreshold-1)) {
                val spent = level-1
                val raw = "1|$level|$xp|$spent|$spent|0|0|0|5|3"
                val p = CharacterProfileCodec.decode(raw)
                assertTrue(p.level >= level)
                assertEquals(oldTotal + BigInteger.valueOf(xp),
                    CharacterProfileMigration.newTotal(p.level) + BigInteger.valueOf(p.xp))
                assertEquals(spent,p.healthRank)
                assertEquals(spent.toLong()+2L*(p.level-level),p.points)
                assertEquals(5L,p.sessionSerial)
                assertEquals(3,p.rewardedEpisode)
                assertEquals(p,CharacterProfileCodec.decode(CharacterProfileCodec.encode(p)))
            }
            oldTotal += BigInteger.valueOf(legacyThreshold)
            newTotal += BigInteger.valueOf(CharacterProfile.threshold(level))
        }
        assertEquals(CharacterProfile(),CharacterProfileCodec.decode("1|1|0|0|0|0|0|0|0|0"))
        val p = CharacterProfileCodec.decode("1|1|29|0|0|0|0|0|1|2")
        assertEquals(2,p.level)
        assertEquals(9L,p.xp)
        assertEquals(2L,p.points)
    }

    @Test fun largeMigrationBoundedAndInvalidLegacyRecordsFailClosed() {
        val p = CharacterProfileCodec.decode("1|1000000|1234567|1999998|0|0|0|0|1|2")
        assertEquals(CharacterProfileMigration.legacyTotal(1000000) + BigInteger.valueOf(1234567),
            CharacterProfileMigration.newTotal(p.level) + BigInteger.valueOf(p.xp))
        assertEquals(2L*(p.level-1),p.points)
        for (bad in listOf("1|1|30|0|0|0|0|0|0|0",
            "1|1|0|2|0|0|0|0|0|0","1|2|0|2|-1|1|0|0|0|0",
            "1|2|0|2|0|0|0|0|-1|0","2|1|20|0|0|0|0|0|0|0",
            "3|1|0|0|0|0|0|0|0|0")) {
            assertTrue(bad,runCatching { CharacterProfileCodec.decode(bad) }.isFailure)
        }
    }
}
