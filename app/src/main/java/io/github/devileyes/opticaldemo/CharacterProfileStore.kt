package io.github.devileyes.opticaldemo

import android.content.Context
import io.github.devileyes.opticaldemo.game.CharacterProfile
import io.github.devileyes.opticaldemo.game.CharacterProfileCodec

/** Local-only single-record storage, separate from settings and temporary scene state. */
class CharacterProfileStore(context: Context) {
    private val preferences = context.getSharedPreferences("character_profile", Context.MODE_PRIVATE)

    fun load(): CharacterProfile {
        val encoded = preferences.getString("profile", null) ?: return CharacterProfile()
        val profile = CharacterProfileCodec.decode(encoded)
        // Persist the migrated record atomically before exposing it to game
        // transactions. A failed write is handled by the existing read-error
        // guard; the old record is never replaced with an empty profile.
        if (encoded.substringBefore('|').toInt() != CharacterProfile.SCHEMA) {
            check(save(profile)) { "Unable to persist migrated character profile" }
        }
        return profile
    }

    /** Synchronous acknowledgement; the caller exposes a failure and may retry. */
    fun save(profile: CharacterProfile): Boolean =
        preferences.edit().putString("profile", CharacterProfileCodec.encode(profile)).commit()
}
