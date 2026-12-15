package io.github.devileyes.opticaldemo.game

/** Migration transaction: acknowledge a private copy of the exact old record
 * before replacing the active record. No automatic restore or replay. */
internal object CharacterProfilePersistence {
    fun load(encoded: String?, readOriginal: () -> String?,
             writeOriginal: (String) -> Boolean,
             writeCurrent: (String) -> Boolean): CharacterProfile {
        if (encoded == null) {
            // Do not silently reset if the primary record is missing but the
            // original migration backup survives.
            check(readOriginal() == null) { "Profile missing; original retained" }
            return CharacterProfile()
        }
        val profile = CharacterProfileCodec.decode(encoded)
        if (encoded.substringBefore('|').toInt() == CharacterProfile.SCHEMA) return profile
        val original = readOriginal()
        if (original == null) {
            check(writeOriginal(encoded)) { "Unable to preserve original profile" }
            check(readOriginal() == encoded) { "Original profile backup mismatch" }
        } else {
            // A retry after interruption may reuse only the identical backup.
            // Conflicting records are retained for diagnosis, never overwritten.
            check(original == encoded) { "Existing original profile differs" }
        }
        check(writeCurrent(CharacterProfileCodec.encode(profile))) {
            "Unable to persist migrated character profile; original retained"
        }
        return profile
    }
}
