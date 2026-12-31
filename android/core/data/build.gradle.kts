plugins {
    id("com.android.library")
}

android {
    namespace = "com.cleartune.music.core.data"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    defaultConfig {
        minSdk = 34
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    api(project(":core:model"))
    // AppleColors-adjacent colour values in RadioStations are Compose Color data.
    implementation("androidx.compose.ui:ui:1.13.0")
    // ListeningArchive observes Media3 Player/MediaItem only.
    implementation("androidx.media3:media3-common:1.8.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
