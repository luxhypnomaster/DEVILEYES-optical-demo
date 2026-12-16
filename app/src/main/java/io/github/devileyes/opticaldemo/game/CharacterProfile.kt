package io.github.devileyes.opticaldemo.game

/** Four enabled and ten reserved directions of the local fictional profile. */
enum class DevelopmentDirection(val label: String, val enabled: Boolean) {
    HEALTH("Здоровье", true), SHIELD("Щит", true),
    MANA("Прана", true), REGEN("Реген. праны", true),
    LIGHT("Свет", false), DARKNESS("Тьма", false),
    LIFE("Жизнь", false), DEATH("Смерть", false),
    FIRE("Огонь", false), WATER("Вода", false),
    EARTH("Земля", false), AIR("Воздух", false),
    AETHER("Эфир", false), BLOOD("Кровь", false);

    val incrementLabel: String? get() = when (this) {
        HEALTH, SHIELD, MANA -> "+1"
        REGEN -> "+0,2/с"
        else -> null
    }
}

/** Persistent progression, independent of temporary scene state and artwork. */
data class CharacterProfile(
    val level: Int = 1,
    val xp: Long = 0,
    val points: Long = 0,
    val healthRank: Int = 0,
    val shieldRank: Int = 0,
    val manaRank: Int = 0,
    val regenRank: Int = 0,
    val sessionSerial: Long = 0,
    val rewardedEpisode: Int = 0
) {
    init {
        require(level >= 1 && xp >= 0 && xp < threshold(level))
        require(points in 0L..(2L * (level - 1)) && listOf(healthRank, shieldRank, manaRank, regenRank).all { it >= 0 })
        require(points + healthRank.toLong() + shieldRank + manaRank + regenRank == 2L * (level - 1))
        require(sessionSerial >= 0 && rewardedEpisode >= 0)
        // Representation limits only; no gameplay rank ceiling is imposed.
        require(healthRank <= Int.MAX_VALUE - 30 && shieldRank <= Int.MAX_VALUE - 20)
        require(manaRank <= (Int.MAX_VALUE - 56) / 2 && regenRank <= Int.MAX_VALUE - 6)
    }
    companion object {
        const val SCHEMA = 2
        fun threshold(level: Int): Long {
            require(level >= 1)
            return when (level) {
                1 -> 20L
                2 -> 50L
                3 -> 70L
                4 -> 100L
                else -> {
                    val n = level.toLong() - 4L
                    100L + 30L * n + n * (n - 1L)
                }
            }
        }
    }
    val healthBase get() = 20 + healthRank
    val shieldBase get() = 10 + shieldRank
    val manaBaseHalf get() = 56 + 2 * manaRank
    // Rate in tenths of a whole prana unit per second. Saved ranks unchanged.
    val regenTenths get() = 10L + 2L * regenRank
    val regenLabel get() = (regenTenths / 10L).toString() +
        if (regenTenths % 10L == 0L) "" else "," + (regenTenths % 10L)
    fun initialResources() = Resources(Pool(healthBase, healthBase),
        Pool(manaBaseHalf, manaBaseHalf), Pool(0, shieldBase))

    fun rank(d: DevelopmentDirection): Int = when(d) {
        DevelopmentDirection.HEALTH -> healthRank
        DevelopmentDirection.SHIELD -> shieldRank
        DevelopmentDirection.MANA -> manaRank
        DevelopmentDirection.REGEN -> regenRank
        else -> 0
    }

    fun spend(d: DevelopmentDirection): CharacterProfile? {
        if (!d.enabled || points == 0L) return null
        // Guard storage/integer limits instead of inventing a balance cap.
        return runCatching {
            when(d) {
                DevelopmentDirection.HEALTH -> copy(points = points - 1, healthRank = healthRank + 1)
                DevelopmentDirection.SHIELD -> copy(points = points - 1, shieldRank = shieldRank + 1)
                DevelopmentDirection.MANA -> copy(points = points - 1, manaRank = manaRank + 1)
                DevelopmentDirection.REGEN -> copy(points = points - 1, regenRank = regenRank + 1)
                else -> error("Reserved")
            }
        }.getOrNull()
    }

    fun newSession(): CharacterProfile {
        require(sessionSerial < Long.MAX_VALUE)
        return copy(sessionSerial = sessionSerial + 1L, rewardedEpisode = 0)
    }

    /** Only the active session can credit a monotonically numbered victory. */
    fun awardVictory(serial: Long, episode: Int, creatureLevel: Int): CharacterProfile {
        require(creatureLevel >= 1)
        if (serial != sessionSerial || episode <= rewardedEpisode) return this
        var nextLevel = level
        val reward = 10L * creatureLevel
        require(xp <= Long.MAX_VALUE - reward)
        var remaining = xp + reward
        var free = points
        while (remaining >= threshold(nextLevel)) {
            remaining -= threshold(nextLevel)
            require(nextLevel < Int.MAX_VALUE)
            nextLevel++
            free += 2L
        }
        return copy(level = nextLevel, xp = remaining, points = free, rewardedEpisode = episode)
    }
}
