package io.github.devileyes.opticaldemo

import android.content.Context
import io.github.devileyes.opticaldemo.game.CharacterProfile
import io.github.devileyes.opticaldemo.game.CharacterProfileCodec
import io.github.devileyes.opticaldemo.game.CharacterProfilePersistence

/** Local-only single-record storage, separate from settings and temporary scene state. */
class CharacterProfileStore(context: Context) {
    private val preferences = context.getSharedPreferences("character_profile", Context.MODE_PRIVATE)
    // Private app storage; AndroidManifest allowBackup=false. The migration
    // snapshot is not a second active profile and is never spent or replayed.
    private val original = context.getSharedPreferences("character_profile_migration_backup", Context.MODE_PRIVATE)

    fun load(): CharacterProfile = CharacterProfilePersistence.load(
        preferences.getString("profile", null),
        { original.getString("schema1_original", null) },
        { raw -> original.edit().putString("schema1_original", raw).commit() },
        { raw -> preferences.edit().putString("profile", raw).commit() }
    )

    /** Synchronous acknowledgement; the caller exposes a failure and may retry. */
    fun save(profile: CharacterProfile): Boolean =
        preferences.edit().putString("profile", CharacterProfileCodec.encode(profile)).commit()
}
