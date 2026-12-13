package io.github.devileyes.opticaldemo

import android.content.Context
import io.github.devileyes.opticaldemo.game.CharacterProfile
import io.github.devileyes.opticaldemo.game.CharacterProfileCodec

/** Local-only single-record storage, separate from settings and temporary scene state. */
class CharacterProfileStore(context: Context) {
    private val preferences = context.getSharedPreferences("character_profile", Context.MODE_PRIVATE)

    fun load(): CharacterProfile {
        val encoded = preferences.getString("profile", null) ?: return CharacterProfile()
        return CharacterProfileCodec.decode(encoded)
    }

    /** Synchronous acknowledgement; the caller exposes a failure and may retry. */
    fun save(profile: CharacterProfile): Boolean =
        preferences.edit().putString("profile", CharacterProfileCodec.encode(profile)).commit()
}
