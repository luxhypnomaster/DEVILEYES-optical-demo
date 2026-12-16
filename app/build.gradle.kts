import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import java.security.MessageDigest
import java.util.zip.ZipFile
import java.util.Locale

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// PK-011: the protected control run builds A at 9 and B at 10.
val controlVersion = providers.gradleProperty("devileyesControlVersionCode").map { raw ->
    raw.toInt().also { require(it == 9 || it == 10) }
}.orElse(10)

val releaseVersion = providers.gradleProperty("devileyesReleaseVersionCode").map { raw ->
    raw.toInt().also { require(it in 11..999_999_999) }
}

android {
    namespace = "io.github.devileyes.opticaldemo"
    compileSdk = 35

    androidResources { noCompress += listOf("mp3", "wav") }

    defaultConfig {
        applicationId = "io.github.devileyes.opticaldemo"
        minSdk = 23
        targetSdk = 35
        versionCode = releaseVersion.orElse(controlVersion).get()
        versionName = "0.1.8-signing-review"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    val cameraX = "1.4.2"
    implementation("androidx.activity:activity:1.10.1")
    implementation("androidx.core:core:1.15.0")
    implementation("androidx.camera:camera-camera2:$cameraX")
    implementation("androidx.camera:camera-lifecycle:$cameraX")
    implementation("androidx.camera:camera-view:$cameraX")
    testImplementation("junit:junit:4.13.2")
}


// PK-016: no functional release is allowed without the five unchanged originals.
val requiredGrimoire = mapOf(
    "01_art_of_magic.png" to "69384646c266c7d7a18e4363a9e1444bf54d70d48d101f39040fb1a5dd105d0c",
    "02_light.png" to "9cbac4929750714ae6e6de2ab089bc7aeabd73c6c7da816a7aad68dd9004fa84",
    "03_life.png" to "31beca9dfd0903ffac416d9a1d5b0dbd9c5407edccd6e4dbf3ec5ccc3255db15",
    "04_darkness.png" to "854cec3f33bd7280d32a71d8d413808fdae71c1e73f77e22b729528863d0f56d",
    "05_death.png" to "0958e82445910246d89511e8dcf409818e18be472cd61aa950c6d520a20684b7"
)
val bookDirectory = layout.projectDirectory.dir("src/main/assets/art09/grimoire/full")
val verifyOriginalGrimoire by tasks.registering {
    doLast {
        requiredGrimoire.forEach { (name, expected) ->
            val file = bookDirectory.file(name).asFile
            check(file.isFile) { "PK-016 missing original: " + name }
            val actual = MessageDigest.getInstance("SHA-256")
                .digest(file.readBytes()).joinToString("") { "%02x".format(it.toInt() and 255) }
            check(actual == expected) { "PK-016 original SHA-256 mismatch: " + name }
        }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    dependsOn(verifyOriginalGrimoire)
}


// WP-AUDIO: reconstruct the exact approved archive offline. No bundled
// generator scripts are executed or packaged. The only output is audio assets.
val audioSourceParts = layout.projectDirectory.dir("audio-library/v0.3")
val generatedAudioAssets = layout.buildDirectory.dir("generated/devileyesAudio/assets")
val prepareAudioAssets by tasks.registering {
    inputs.dir(audioSourceParts)
    inputs.property("archiveSha256", "d5fa7ce1344aa980fa7a54e7418371409336c1f7ab2c0086cfe1c894feebb4b7")
    outputs.dir(generatedAudioAssets)
    doLast {
        fun hash(input: java.io.InputStream): String {
            val digest = MessageDigest.getInstance("SHA-256")
            input.use {
                val buffer = ByteArray(65536)
                while (true) {
                    val count = it.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        }
        val archive = File(temporaryDir, "audio-v0.3.zip")
        val parts = (0 until 59).map { audioSourceParts.file("part%02d.bin".format(Locale.ROOT, it)).asFile }
        check(parts.all { it.isFile } && parts.sumOf { it.length() } == 45672015L)
        archive.outputStream().buffered().use { out ->
            parts.forEach { part -> part.inputStream().use { it.copyTo(out) } }
        }
        try {
            check(hash(archive.inputStream()) == "d5fa7ce1344aa980fa7a54e7418371409336c1f7ab2c0086cfe1c894feebb4b7")
            val dest = generatedAudioAssets.get().asFile
            dest.deleteRecursively()
            dest.mkdirs()
            ZipFile(archive).use { zip ->
                val entries = zip.entries().asSequence().toList()
                val names = entries.map { it.name }
                check(entries.none { it.isDirectory } && names.toSet().size == names.size)
                val sums = zip.getInputStream(zip.getEntry("SHA256SUMS.txt")).bufferedReader().useLines { lines ->
                    lines.filter { it.isNotBlank() }.map { line ->
                        val match = Regex("^([a-f0-9]{64})[ \\t]+\\*?(.+)$").matchEntire(line)
                            ?: error("Invalid SHA256SUMS entry")
                        match.groupValues[2] to match.groupValues[1]
                    }.toList()
                }
                check(sums.size == 51 && sums.map { it.first }.toSet().size == sums.size)
                check(sums.map { it.first }.toSet() == names.toSet() - "SHA256SUMS.txt")
                for ((name, expected) in sums) {
                    val entry = requireNotNull(zip.getEntry(name))
                    check(hash(zip.getInputStream(entry)) == expected) { "Audio source checksum mismatch: " + name }
                    if (name.startsWith("assets/audio/")) {
                        val relative = name.removePrefix("assets/")
                        check(relative.split('/').none { it.isEmpty() || it == "." || it == ".." })
                        check(!relative.contains('\\'))
                        val target = File(dest, relative)
                        check(target.canonicalFile.toPath().startsWith(dest.canonicalFile.toPath()))
                        target.parentFile.mkdirs()
                        zip.getInputStream(entry).use { input -> target.outputStream().use { input.copyTo(it) } }
                        check(hash(target.inputStream()) == expected)
                    }
                }
                val packaged = names.filter { it.startsWith("assets/audio/") }
                check(packaged.count { it.endsWith(".mp3") } == 9)
                check(packaged.count { it.endsWith(".wav") } == 36)
                check(packaged.size == 47 && "assets/audio/manifest.json" in packaged &&
                    "assets/audio/audio_events.json" in packaged)
                logger.lifecycle("Verified audio v0.3: 9 MP3, 36 WAV, 2 JSON")
            }
        } finally {
            archive.delete()
        }
    }
}
android.sourceSets.getByName("main").assets.srcDir(generatedAudioAssets)
tasks.matching { it.name == "preBuild" || (it.name.startsWith("merge") && it.name.endsWith("Assets")) }.configureEach {
    dependsOn(prepareAudioAssets)
}


// WP-04 Water4560 v0.2: preserve the entire verified source archive in
// versioned parts; only the 30 original RGBA frames are packaged into APK assets.
val waterSourceParts = layout.projectDirectory.dir("water-library/v0.2")
val generatedWaterAssets = layout.buildDirectory.dir("generated/devileyesWater4560/assets")
val prepareWater4560Assets by tasks.registering {
    inputs.dir(waterSourceParts)
    inputs.property("archiveSha256", "20b73edafb96d2440cc45a7322710f9f1712f53b320cf778d2e46eef13c2bef3")
    outputs.dir(generatedWaterAssets)
    doLast {
        fun hash(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
        val archive = File(temporaryDir, "water-v0.2.zip")
        val parts = (0 until 8).map { waterSourceParts.file("part%02d.bin".format(Locale.ROOT, it)).asFile }
        check(parts.all { it.isFile } && parts.sumOf { it.length() } == 4285652L)
        archive.outputStream().buffered().use { out ->
            parts.forEach { part -> part.inputStream().use { it.copyTo(out) } }
        }
        try {
            check(hash(archive.readBytes()) == "20b73edafb96d2440cc45a7322710f9f1712f53b320cf778d2e46eef13c2bef3")
            val dest = generatedWaterAssets.get().asFile
            dest.deleteRecursively()
            val out = File(dest, "wp04/water4560/v02")
            out.mkdirs()
            ZipFile(archive).use { zip ->
                val entries = zip.entries().asSequence().toList()
                val names = entries.map { it.name }
                check(entries.none { it.isDirectory } && names.toSet().size == names.size)
                val sums = zip.getInputStream(requireNotNull(zip.getEntry("SHA256SUMS.txt")))
                    .bufferedReader().useLines { lines ->
                        lines.filter { it.isNotBlank() }.map { line ->
                            val match = Regex("^([a-f0-9]{64})[ \\t]+\\*?(.+)$").matchEntire(line)
                                ?: error("Invalid Water4560 SHA256SUMS entry")
                            match.groupValues[2] to match.groupValues[1]
                        }.toList()
                    }
                check(sums.size == 41 && sums.map { it.first }.toSet().size == sums.size)
                check(sums.map { it.first }.toSet() == names.toSet() - "SHA256SUMS.txt")
                for ((name, expected) in sums) {
                    check(hash(zip.getInputStream(requireNotNull(zip.getEntry(name))).use { it.readBytes() }) == expected) {
                        "Water4560 checksum mismatch: " + name
                    }
                }
                val wanted = (0 until 30).map { "frames/water_vfx/%03d.png".format(Locale.ROOT,it) }
                check(names.filter { it.startsWith("frames/") }.toSet() == wanted.toSet())
                for ((i, name) in wanted.withIndex()) {
                    val bytes = zip.getInputStream(requireNotNull(zip.getEntry(name))).use { it.readBytes() }
                    // PNG IHDR color type 6 is truecolor + alpha, 8 bits per component.
                    check(bytes.size > 33 && bytes[24].toInt() == 8 && bytes[25].toInt() == 6)
                    val image = requireNotNull(ImageIO.read(bytes.inputStream()))
                    check(image.width == 360 && image.height == 640 && image.colorModel.hasAlpha())
                    val w = image.width
                    val h = image.height
                    fun alpha(x: Int, y: Int) = image.getRGB(x,y).ushr(24)
                    check((0 until w).all { x -> alpha(x,0) == 0 && alpha(x,h-1) == 0 })
                    check((0 until h).all { y -> alpha(0,y) == 0 && alpha(w-1,y) == 0 })
                    val visible = (0 until h).any { y -> (0 until w).any { x -> alpha(x,y) != 0 } }
                    check(visible == (i in 13..28)) { "Unexpected alpha timing in " + name }
                    File(out, name.substringAfterLast('/')).writeBytes(bytes)
                }
                logger.lifecycle("Verified Water4560 v0.2: 41 checksums, 30 RGBA 360x640 frames, transparent outer edges, 3000 ms, no re-encoding")
            }
        } finally {
            archive.delete()
        }
    }
}
android.sourceSets.getByName("main").assets.srcDir(generatedWaterAssets)
tasks.matching { it.name == "preBuild" || (it.name.startsWith("merge") && it.name.endsWith("Assets")) }.configureEach {
    dependsOn(prepareWater4560Assets)
}


// PK-042: rebuild exactly the supplied reference PNG without resampling,
// recolouring or embedding runtime data. Retain its complete source bytes.
val bestiarySourceParts = layout.projectDirectory.dir("bestiary-library/v0.2")
val generatedBestiaryAssets = layout.buildDirectory.dir("generated/devileyesBestiary/assets")
val prepareBestiaryAssets by tasks.registering {
    inputs.dir(bestiarySourceParts)
    inputs.property("sourceSha256", "b5e7fbda9175f0035f0d291596bb64d3c1903e49a834d671c9e00d516cd28831")
    outputs.dir(generatedBestiaryAssets)
    doLast {
        val parts = (0 until 6).map { bestiarySourceParts.file("part%02d.bin".format(Locale.ROOT, it)).asFile }
        check(parts.all { it.isFile } && parts.sumOf { it.length() } == 3205596L)
        val bytes = ByteArrayOutputStream().apply {
            parts.forEach { part -> part.inputStream().use { it.copyTo(this) } }
        }.toByteArray()
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        check(hash == "b5e7fbda9175f0035f0d291596bb64d3c1903e49a834d671c9e00d516cd28831")
        check(bytes.take(8).map { it.toInt() and 255 } == listOf(137,80,78,71,13,10,26,10))
        val image = requireNotNull(ImageIO.read(bytes.inputStream()))
        check(image.width == 936 && image.height == 1664)
        check(image.width * 16 == image.height * 9)
        val dest = generatedBestiaryAssets.get().asFile
        dest.deleteRecursively()
        val target = File(dest, "art09/bestiary/rysminog_v02.png")
        target.parentFile.mkdirs()
        target.writeBytes(bytes)
        logger.lifecycle("Verified PK-042 bestiary v0.2: SHA-256, 936x1664, 9:16, original PNG bytes")
    }
}
android.sourceSets.getByName("main").assets.srcDir(generatedBestiaryAssets)
tasks.matching { it.name == "preBuild" || (it.name.startsWith("merge") && it.name.endsWith("Assets")) }.configureEach {
    dependsOn(prepareBestiaryAssets)
}


// RELEASE-V18-HUD-01 stage 03: preserve the complete 09/07 source archive.
// Only the 14 original runtime PNGs are extracted into APK assets; QC stays in source.
val minimalHudSource = layout.projectDirectory.dir("hud-library/v0.2")
val generatedMinimalHudAssets = layout.buildDirectory.dir("generated/devileyesMinimalHud/assets")
val minimalHudDimensions = mapOf(
    "bars/health_fill.png" to (2 to 96),
    "bars/health_mini.png" to (48 to 2),
    "bars/prana_fill.png" to (2 to 96),
    "bars/prana_mini.png" to (48 to 2),
    "bars/shared_track.png" to (8 to 96),
    "bars/shield_fill.png" to (2 to 96),
    "bars/shield_mini.png" to (48 to 2),
    "card/effect_outline.png" to (36 to 36),
    "card/frame.png" to (360 to 132),
    "icons/health.png" to (118 to 118),
    "icons/prana_rainbow.png" to (118 to 118),
    "icons/shield.png" to (118 to 118),
    "navigation/pentagram.png" to (143 to 143),
    "portrait/rysminog.png" to (192 to 192)
)
val prepareMinimalHudAssets by tasks.registering {
    inputs.dir(minimalHudSource)
    inputs.property("archiveSha256", "3fc22e01d4bfaef7356c761ef36593654ad79fc550b4d0f1d44303cdc0b527e8")
    inputs.property("assetDimensions", minimalHudDimensions.mapValues { (_, v) -> "${v.first}x${v.second}" })
    outputs.dir(generatedMinimalHudAssets)
    doLast {
        fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
        val parts = (0 until 4).map { minimalHudSource.file("part%02d.bin".format(Locale.ROOT, it)).asFile }
        check(parts.all { it.isFile } && parts.map { it.length() } == listOf(153960L, 153960L, 153960L, 153957L))
        val archive = File(temporaryDir, "hud-v02.zip")
        try {
            archive.outputStream().use { out -> parts.forEach { part -> part.inputStream().use { it.copyTo(out) } } }
            check(hash(archive.readBytes()) == "3fc22e01d4bfaef7356c761ef36593654ad79fc550b4d0f1d44303cdc0b527e8") { "HUD original archive SHA-256 mismatch" }
            val dest = generatedMinimalHudAssets.get().asFile
            dest.deleteRecursively()
            ZipFile(archive).use { zip ->
                val entries = zip.entries().toList()
                val names = entries.map { it.name }
                check(entries.none { it.isDirectory } && names.toSet().size == names.size)
                fun read(name: String) = zip.getInputStream(requireNotNull(zip.getEntry(name))).use { it.readBytes() }
                val sums = read("SHA256SUMS.txt").decodeToString().lineSequence().filter { it.isNotBlank() }.map { line ->
                    val match = Regex("^([0-9a-f]{64})  (.+)$").matchEntire(line)
                        ?: error("Invalid HUD SHA256SUMS entry")
                    match.groupValues[2] to match.groupValues[1]
                }.toList()
                check(sums.size == 20 && sums.map { it.first }.toSet().size == 20)
                check(sums.map { it.first }.toSet() == names.toSet() - "SHA256SUMS.txt")
                sums.forEach { (name, expected) -> check(hash(read(name)) == expected) { "HUD checksum mismatch: " + name } }
                check(names.filter { it.startsWith("assets/") }.toSet() ==
                    minimalHudDimensions.keys.map { "assets/" + it }.toSet())
                val assetHashes = mutableSetOf<String>()
                minimalHudDimensions.forEach { (name, dimensions) ->
                    val bytes = read("assets/" + name)
                    check(assetHashes.add(hash(bytes))) { "Duplicate HUD PNG: " + name }
                    check(bytes.size > 33 && bytes.take(8).map { it.toInt() and 255 } == listOf(137,80,78,71,13,10,26,10))
                    check(bytes[24].toInt() == 8 && bytes[25].toInt() == 6) { "HUD PNG must be RGBA: " + name }
                    val image = requireNotNull(ImageIO.read(bytes.inputStream()))
                    check(image.width == dimensions.first && image.height == dimensions.second && image.colorModel.hasAlpha())
                    if (name == "bars/shared_track.png") {
                        val alpha = listOf(200, 200, 0, 200, 200, 0, 200, 200)
                        check((0 until image.height).all { y ->
                            alpha.indices.all { x -> (image.getRGB(x, y) ushr 24) == alpha[x] }
                        }) { "HUD track alpha columns mismatch" }
                    }
                    val target = File(dest, "art09/hud_minimal/v0.2/" + name)
                    target.parentFile.mkdirs()
                    target.writeBytes(bytes)
                    check(hash(target.readBytes()) == hash(bytes))
                }
                check(assetHashes.size == 14)
                logger.lifecycle("Verified minimal HUD v0.2: original archive SHA-256, 20 checksums, 14 unique RGBA PNGs, 8 px track, no re-encoding")
            }
        } finally {
            archive.delete()
        }
    }
}
android.sourceSets.getByName("main").assets.srcDir(generatedMinimalHudAssets)
tasks.matching { it.name == "preBuild" || (it.name.startsWith("merge") && it.name.endsWith("Assets")) }.configureEach {
    dependsOn(prepareMinimalHudAssets)
}
