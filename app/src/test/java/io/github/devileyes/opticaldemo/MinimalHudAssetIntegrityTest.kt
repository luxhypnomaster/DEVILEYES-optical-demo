package io.github.devileyes.opticaldemo

import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import org.junit.Assert.*
import org.junit.Test

class MinimalHudAssetIntegrityTest {
    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }

    @Test fun onlyOriginalFourPrinciplesAndSourceManifestArePackaged() {
        val assets = listOf(File("src/main/assets"), File("app/src/main/assets"))
            .first { File(it, "art09/hud/minimal_principles.zip").isFile }
        val file = File(assets, "art09/hud/minimal_principles.zip")
        assertEquals("3f79d2f7aa258041890b15d8d27c6665ab2e1e5fb4ca332f09bb17b4cd8410c1", sha(file.readBytes()))
        val expected = mapOf(
            "death.png" to "40ab1e4dbf5a7772fa1e41ec533e140263a2903a527e007b75585d2fe8c0311f",
            "light.png" to "e41a130b3848f10bff20af1d8ef99af67d71ef9990fd6a6cf31f3e5cd83d0ca6",
            "darkness.png" to "77b6d67bd10a4bd86bf4bde5a5400ab402cbf04f2f3ccd6f928f646d61248b57",
            "life.png" to "2a7ce852ccc39e198ffdad5c440c41848c6cc6b20ca7e9be846d115b5932ba68"
        )
        val found = mutableSetOf<String>()
        ZipInputStream(file.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                assertTrue(found.add(entry.name))
                val bytes = zip.readBytes()
                if (entry.name != "manifest.json") assertEquals(expected.getValue(entry.name), sha(bytes))
                zip.closeEntry()
            }
        }
        assertEquals(expected.keys + "manifest.json", found)
    }
}
