import java.security.MessageDigest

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
