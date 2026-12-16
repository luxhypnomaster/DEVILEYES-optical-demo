package io.github.devileyes.opticaldemo.game

import org.junit.Assert.*
import org.junit.Test

class CharacterProfilePersistenceTest {
    private val old = "1|4|100|2|1|1|1|1|7|8"
    private val migrated = "2|6|0|6|1|1|1|1|7|8"

    private class Storage(var current: String?, var original: String? = null) {
        val writes = mutableListOf<String>()
        var failOriginal = false
        var failCurrent = false
        fun load() = CharacterProfilePersistence.load(current, { original },
            { value ->
                writes.add("original")
                if (failOriginal) false else { original = value; true }
            },
            { value ->
                writes.add("current")
                if (failCurrent) false else { current = value; true }
            })
    }

    @Test fun backupFirstThenExactlyOneMigrationAndNoRepeatCredit() {
        val disk = Storage(old)
        val p = disk.load()
        assertEquals(listOf("original","current"), disk.writes)
        assertEquals(old, disk.original)
        assertEquals(migrated, disk.current)
        repeat(5) { assertEquals(p, disk.load()) }
        assertEquals(listOf("original","current"), disk.writes)
        assertEquals(p,p.awardVictory(7,8,1))
        val spent = requireNotNull(p.spend(DevelopmentDirection.HEALTH))
        disk.current = CharacterProfileCodec.encode(spent)
        assertEquals(spent,disk.load())
        assertEquals(old,disk.original)
        assertEquals(5L,spent.points)
        assertEquals(2,spent.healthRank)
    }

    @Test fun failedBackupPreventsAnyPrimaryChange() {
        val disk = Storage(old).apply { failOriginal = true }
        assertTrue(runCatching { disk.load() }.isFailure)
        assertEquals(listOf("original"),disk.writes)
        assertEquals(old,disk.current)
        assertNull(disk.original)
    }

    @Test fun interruptedMigrationRetainsBackupAndRetryIsIdempotent() {
        val disk = Storage(old).apply { failCurrent = true }
        assertTrue(runCatching { disk.load() }.isFailure)
        assertEquals(old,disk.original)
        assertEquals(old,disk.current)
        disk.failCurrent = false
        assertEquals(migrated, CharacterProfileCodec.encode(disk.load()))
        assertEquals(listOf("original","current","current"),disk.writes)
        assertEquals(old,disk.original)
        assertEquals(migrated,disk.current)
    }

    @Test fun conflictingOrMissingPrimaryFailsClosedWithoutOverwriting() {
        val conflict = Storage(old,"different original")
        assertTrue(runCatching { conflict.load() }.isFailure)
        assertEquals(old,conflict.current)
        assertEquals("different original",conflict.original)
        assertTrue(conflict.writes.isEmpty())
        val missing = Storage(null,old)
        assertTrue(runCatching { missing.load() }.isFailure)
        assertEquals(old,missing.original)
        assertTrue(missing.writes.isEmpty())
        val corrupt = Storage("1|broken")
        assertTrue(runCatching { corrupt.load() }.isFailure)
        assertTrue(corrupt.writes.isEmpty())
    }

    @Test fun freshAndAlreadyCurrentRequireNoMigrationWrites() {
        val fresh = Storage(null)
        assertEquals(CharacterProfile(),fresh.load())
        assertTrue(fresh.writes.isEmpty())
        val current = Storage(migrated)
        assertEquals(migrated,CharacterProfileCodec.encode(current.load()))
        assertTrue(current.writes.isEmpty())
    }
}
