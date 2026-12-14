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
