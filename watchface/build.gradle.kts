plugins {
    alias(libs.plugins.android.application)
}

// Watch Face Format face: resources only, no code. The system renders watchface.xml.
android {
    namespace = "com.g3rww.glucoface.watchface"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.g3rww.glucoface.watchface"
        minSdk = 33 // Wear OS 4+ (WFF v2). Galaxy Watch8 runs Wear OS 6.
        targetSdk = 35
        versionCode = 2
        versionName = "1.1"
    }

    buildTypes {
        release {
            // Never shrink: drawables are referenced only from res/raw/watchface.xml,
            // so the resource shrinker would think they are unused and strip them.
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }
}
