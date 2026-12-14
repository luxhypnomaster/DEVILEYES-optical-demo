package io.github.devileyes.opticaldemo.game

/** Versioned single record. Old valid records migrate; malformed/future data fail closed. */
object CharacterProfileCodec {
    fun encode(p: CharacterProfile): String = listOf(
        CharacterProfile.SCHEMA, p.level, p.xp, p.points, p.healthRank,
        p.shieldRank, p.manaRank, p.regenRank, p.sessionSerial, p.rewardedEpisode
    ).joinToString("|")

    fun decode(encoded: String): CharacterProfile {
        val fields = encoded.split('|')
        require(fields.size == 10)
        val schema = fields[0].toInt()
        require(schema == 1 || schema == CharacterProfile.SCHEMA)
        val level = fields[1].toInt()
        val xp = fields[2].toLong()
        val points = fields[3].toLong()
        val health = fields[4].toInt()
        val shield = fields[5].toInt()
        val mana = fields[6].toInt()
        val regen = fields[7].toInt()
        val serial = fields[8].toLong()
        val rewarded = fields[9].toInt()
        return if (schema == 1) CharacterProfileMigration.fromV1(
            level, xp, points, health, shield, mana, regen, serial, rewarded)
        else CharacterProfile(level, xp, points, health, shield, mana, regen, serial, rewarded)
    }
}
