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
