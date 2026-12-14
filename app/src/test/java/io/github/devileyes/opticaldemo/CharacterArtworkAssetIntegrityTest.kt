package io.github.devileyes.opticaldemo

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import org.junit.Assert.*
import org.junit.Test

class CharacterArtworkAssetIntegrityTest {
    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }

    @Test fun exactWorkingAssetsAndLayoutOnlyArePackaged() {
        val path = "art09/character/v02"
        val root = listOf(File("src/main/assets"), File("app/src/main/assets"))
            .first { File(it, path).isDirectory }
        val hashes = listOf(
            "b954e7610ad6c2959af1df5a473f24940e5e3e36ce17733f7954de4b7d67c11c",
            "e276e159da68661c38b7bbad6eff3d260923bfb626edaf2457bc508a3382d0e7",
            "481a16d7dc2d39c03735871df62fdf8803aea22f4a02b199a085e55b40c0d2bf")
        val bytes = ByteArrayOutputStream().apply {
            for (i in hashes.indices) {
                val part = File(root, path + "/part" + i + ".bin").readBytes()
                assertEquals(hashes[i], sha(part))
                write(part)
            }
        }.toByteArray()
        assertEquals(2005621, bytes.size)
        assertEquals("e4d63da17bffffe2a35388bfce5ffa7c2296e572f8b86fb426641baadca3376a", sha(bytes))

        val expected = mapOf(
            "assets/back_to_menu.png" to (96 to 96),
            "assets/background.png" to (936 to 1664),
            "assets/icons/air.png" to (84 to 84),
            "assets/icons/blood.png" to (118 to 118),
            "assets/icons/darkness.png" to (192 to 192),
            "assets/icons/death.png" to (192 to 192),
            "assets/icons/earth.png" to (84 to 84),
            "assets/icons/ether.png" to (84 to 84),
            "assets/icons/fire.png" to (84 to 84),
            "assets/icons/health.png" to (118 to 118),
            "assets/icons/life.png" to (192 to 192),
            "assets/icons/light.png" to (192 to 192),
            "assets/icons/prana.png" to (118 to 118),
            "assets/icons/prana_regen.png" to (118 to 118),
            "assets/icons/shield.png" to (118 to 118),
            "assets/icons/water.png" to (84 to 84),
            "assets/plus_active.png" to (80 to 80),
            "assets/plus_disabled.png" to (80 to 80),
            "assets/return_to_game.png" to (143 to 143),
            "assets/row.png" to (396 to 112),
            "assets/status_panel.png" to (360 to 64),
            "assets/top_emblem.png" to (78 to 78),
            "assets/xp_fill.png" to (744 to 22),
            "assets/xp_frame.png" to (227 to 38))
        val found = mutableSetOf<String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                assertTrue(found.add(entry.name))
                val content = zip.readBytes()
                when (entry.name) {
                    "manifest.json" -> assertEquals("f584e893ce58fe2be66c584047314bcd06ed05d3eda0214431afe99698108ca1", sha(content))
                    "layout/layout_contract.json" -> assertEquals("f042e42c52a71f5338a1bb7d3a959ab7730df9247ad0145c5c0705ebd34d122f", sha(content))
                    else -> {
                        val (w,h) = expected.getValue(entry.name)
                        val header = ByteBuffer.wrap(content)
                        assertEquals(w, header.getInt(16))
                        assertEquals(h, header.getInt(20))
                        assertEquals(8, content[24].toInt())
                        assertEquals(6, content[25].toInt())
                    }
                }
                zip.closeEntry()
            }
        }
        assertEquals(expected.keys + setOf("manifest.json", "layout/layout_contract.json"), found)
    }
}
