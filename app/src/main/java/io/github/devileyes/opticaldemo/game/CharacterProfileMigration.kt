package io.github.devileyes.opticaldemo.game

import java.math.BigInteger

/** Migrate the actual schema-1 curve shipped through APK v16.
 * Preserve earned lifetime XP, all allocated ranks, and the victory ledger.
 * Credit only the difference in earned levels. Never replay a victory.
 * BigInteger is used only during migration, so no artificial balance cap or
 * arithmetic wrap is introduced by summing a lifetime of Long thresholds.
 */
internal object CharacterProfileMigration {
    private fun big(n: Long) = BigInteger.valueOf(n)
    private fun sum1(n: BigInteger) = n * (n + big(1)) / big(2)
    private fun sum2(n: BigInteger) = n * (n + big(1)) * (n * big(2) + big(1)) / big(6)

    fun legacyThreshold(level: Int): Long {
        require(level >= 1)
        val k = level.toLong() - 1
        val multiplier = 10L * (1L + 2L * k)
        val count = 3L + k / 5L
        require(multiplier <= Long.MAX_VALUE / count)
        return multiplier * count
    }

    /** Sum old T(1)..T(level-1), in groups of five, in constant time. */
    fun legacyTotal(level: Int): BigInteger {
        require(level >= 1)
        val k = level.toLong() - 1L
        val q = big(k / 5L)
        val r = big(k % 5L)
        val kb = big(k)
        val weighted = big(50) * sum2(q - big(1)) +
            big(25) * sum1(q - big(1)) + q * r * (big(10) * q + r)
        return big(30) * kb * kb + big(10) * weighted
    }

    /** Sum new T(1)..T(level-1) without enumerating historical levels. */
    fun newTotal(level: Int): BigInteger {
        require(level >= 1)
        if (level <= 5) return big(listOf(0L,20L,70L,140L,240L)[level-1])
        val n = big(level.toLong() - 5L)
        return big(240) + big(100) * n + big(29) * sum1(n) + sum2(n)
    }

    fun fromV1(level: Int, xp: Long, points: Long,
               health: Int, shield: Int, mana: Int, regen: Int,
               serial: Long, rewarded: Int): CharacterProfile {
        // Validate legacy record *before* translating it. Do not repair
        // corrupt records into superficially valid new profiles.
        require(level >= 1 && xp >= 0 && xp < legacyThreshold(level))
        require(points in 0L..(2L * (level - 1)))
        require(listOf(health,shield,mana,regen).all { it >= 0 })
        require(points + health.toLong() + shield + mana + regen == 2L * (level - 1))
        require(health <= Int.MAX_VALUE - 30 && shield <= Int.MAX_VALUE - 20)
        require(mana <= (Int.MAX_VALUE - 56) / 2 && regen <= Int.MAX_VALUE - 6)
        require(serial >= 0 && rewarded >= 0)
        val total = legacyTotal(level) + big(xp)
        // The adopted curve is lower than the legacy curve. Existing earned
        // levels cannot be revoked. A binary search bounds migration work.
        require(total >= newTotal(level))
        var lo = level
        var hi = Int.MAX_VALUE
        while (lo < hi) {
            val mid = (lo.toLong() + (hi.toLong() - lo + 1L) / 2L).toInt()
            if (newTotal(mid) <= total) lo = mid else hi = mid - 1
        }
        val remaining = total - newTotal(lo)
        require(remaining.signum() >= 0 && remaining < big(CharacterProfile.threshold(lo))) {
            "Migrated progression exceeds representable level"
        }
        return CharacterProfile(lo, remaining.toLong(),
            points + 2L * (lo.toLong() - level), health, shield, mana, regen, serial, rewarded)
    }
}
