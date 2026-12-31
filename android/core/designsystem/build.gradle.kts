plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.cleartune.music.core.designsystem"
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
    buildFeatures {
        compose = true
    }
}

dependencies {
    // Public design-system API: consumers may pass Backdrop instances directly.
    api("io.github.kyant0:backdrop:2.0.2")
    // G2 continuous corner shapes (Apache-2.0) shared by cards, pills and sheets.
    api("io.github.kyant0:capsule:2.1.3")
    api("androidx.compose.ui:ui:1.13.0")
    api("androidx.compose.foundation:foundation:1.13.0")
    testImplementation("junit:junit:4.13.2")
}
