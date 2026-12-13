package io.github.devileyes.opticaldemo.game

/** Versioned, single-record encoding; malformed/future data is never silently overwritten. */
object CharacterProfileCodec {
    fun encode(p: CharacterProfile): String = listOf(
        CharacterProfile.SCHEMA, p.level, p.xp, p.points, p.healthRank,
        p.shieldRank, p.manaRank, p.regenRank, p.sessionSerial, p.rewardedEpisode
    ).joinToString("|")

    fun decode(encoded: String): CharacterProfile {
        val fields = encoded.split('|')
        require(fields.size == 10 && fields[0].toInt() == CharacterProfile.SCHEMA)
        return CharacterProfile(
            level = fields[1].toInt(), xp = fields[2].toLong(), points = fields[3].toLong(),
            healthRank = fields[4].toInt(), shieldRank = fields[5].toInt(),
            manaRank = fields[6].toInt(), regenRank = fields[7].toInt(),
            sessionSerial = fields[8].toLong(), rewardedEpisode = fields[9].toInt())
    }
}
