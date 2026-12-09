package io.github.devileyes.opticaldemo

import java.io.ByteArrayInputStream
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import org.junit.Assert.*
import org.junit.Test

class CentralVfxAssetIntegrityTest {
    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }

    @Test fun bothPreparedVariantsMatchVerifiedRepackedArchives() {
        val assets = listOf(File("src/main/assets"), File("app/src/main/assets"))
            .first { File(it, "pk034").isDirectory }
        val expected = mapOf(
            50 to "c6c77d3f33efe5730d4a83f023b86857f5c76c17ca0e62e62efc024d05a05fcf",
            30 to "9b79cb50082962ee99d5c4d3c366de11dd51cacfc995bf615633cd5993d6eaf8"
        )
        assertEquals(50, CentralVfxTimeline.DEFAULT_OPACITY)
        for ((opacity, hash) in expected) {
            val out = java.io.ByteArrayOutputStream()
            for (i in 0 until CentralVfxTimeline.PART_COUNT) {
                val part = File(assets, CentralVfxTimeline.partPath(opacity, i))
                assertTrue(part.isFile)
                part.inputStream().use { it.copyTo(out) }
            }
            val bytes = out.toByteArray()
            assertEquals(hash, sha256(bytes))
            val keys = mutableSetOf<String>()
            val prefix = "variants_" + opacity + "/"
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    assertTrue(entry.name.startsWith(prefix))
                    val key = entry.name.removePrefix(prefix)
                    assertTrue(keys.add(key))
                    val png = zip.readBytes()
                    assertTrue(png.size > 33)
                    assertArrayEquals(byteArrayOf(-119,80,78,71,13,10,26,10), png.copyOfRange(0,8))
                    val dimension = if (key.startsWith("core_clip/")) 320 else 812
                    assertEquals(dimension, ByteBuffer.wrap(png,16,4).int)
                    assertEquals(dimension, ByteBuffer.wrap(png,20,4).int)
                    assertEquals(8, png[24].toInt())
                    assertEquals(6, png[25].toInt())
                    zip.closeEntry()
                }
            }
            assertEquals(CentralVfxTimeline.expectedKeys, keys)
        }
    }
}
