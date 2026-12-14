package io.github.devileyes.opticaldemo

import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import org.junit.Assert.*
import org.junit.Test

class ContourPrinciplesAssetIntegrityTest {
    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }

    @Test fun approvedContourPngsAndManifestRemainByteExact() {
        val path = "art09/hud/contour_principles.zip"
        val root = listOf(File("src/main/assets"), File("app/src/main/assets"))
            .first { File(it, path).isFile }
        val file = File(root, path)
        assertEquals("d947cfbd1c9e0b0e7e154501af4931808fb77155837ea028b175298489063593", sha(file.readBytes()))
        val expected = mapOf(
            "principles/death.png" to "4b9209481d2e7c3dfe8b9454bcc214578d65377cf4d507359ed96a76714d9d53",
            "principles/light.png" to "05a0e1fc38bcf81a95b5a8ff8e727aa211dd8391bdd489976690c8b7819c4255",
            "principles/darkness.png" to "f31038f87fbc44fcb1331cb7f731db472255eb4da2c39b2220bcddaabab93957",
            "principles/life.png" to "74cc5e59a77217652dda5e8cfdd45b474d4353a815f6acb0706c19302f35ba87",
            "manifest.json" to "c0df1ad846f90b32c23c11be9c8dc879a568e6e9dce37302ee2b6b5dd9469122"
        )
        val found = mutableSetOf<String>()
        ZipInputStream(file.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                assertTrue(found.add(entry.name))
                val bytes = zip.readBytes()
                assertEquals(expected.getValue(entry.name), sha(bytes))
                if (entry.name.endsWith(".png")) {
                    val header = java.nio.ByteBuffer.wrap(bytes)
                    assertEquals(192, header.getInt(16))
                    assertEquals(192, header.getInt(20))
                    assertEquals(8, bytes[24].toInt())
                    assertEquals(6, bytes[25].toInt()) // RGBA
                }
                zip.closeEntry()
            }
        }
        assertEquals(expected.keys, found)
    }
}
