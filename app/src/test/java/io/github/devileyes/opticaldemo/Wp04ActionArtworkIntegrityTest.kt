package io.github.devileyes.opticaldemo

import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test

class Wp04ActionArtworkIntegrityTest {
    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }

    @Test fun importedFramesMatchSourceManifestAndRemainRgba() {
        val assets = listOf(File("src/main/assets"), File("app/src/main/assets"))
            .first { File(it, "wp04/manifests/02_water_spit.json").isFile }
        for (clip in listOf("02_water_spit", "12_melee_attack")) {
            val manifest = File(assets, "wp04/manifests/" + clip + ".json").readText()
            val block = Regex("\"frame_file_sha256\"\\s*:\\s*\\[([^]]+)\\]")
                .find(manifest)!!.groupValues[1]
            val expected = Regex("[0-9a-f]{64}").findAll(block).map { it.value }.toList()
            assertEquals(30, expected.size)
            val dir = File(assets, "wp04/frames/" + clip)
            assertEquals(30, dir.listFiles()!!.count { it.extension == "png" })
            expected.forEachIndexed { index, hash ->
                val bytes = File(dir, "%03d.png".format(java.util.Locale.ROOT, index)).readBytes()
                assertEquals(hash, sha(bytes))
                assertArrayEquals(byteArrayOf(-119,80,78,71,13,10,26,10), bytes.copyOfRange(0,8))
                assertEquals(640, ByteBuffer.wrap(bytes,16,4).int)
                assertEquals(360, ByteBuffer.wrap(bytes,20,4).int)
                assertEquals(8, bytes[24].toInt())
                assertEquals(6, bytes[25].toInt())
            }
        }
    }
}
