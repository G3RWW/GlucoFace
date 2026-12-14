import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.g3rww.glucoface"
    compileSdk = 36

    defaultConfig {
        // Must match the phone app's applicationId (and signing key) for the Data Layer to connect.
        applicationId = "com.g3rww.glucoface"
        minSdk = 33 // Watch Face Push library minimum
        targetSdk = 35
        versionCode = 16
        versionName = "2.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Same key as Android Studio's debug installs, so the phone app can deliver this
            // build as an update to an app installed from Studio (see update/AppUpdater).
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    // Default watch face (installed with this app) + its validation token, from
    // :watchface:packageWatchFacePush.
    sourceSets.getByName("main") {
        assets.srcDir(rootProject.layout.buildDirectory.dir("watchfacepush/wear-assets").get().asFile)
        res.srcDir(rootProject.layout.buildDirectory.dir("watchfacepush/wear-res").get().asFile)
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.play.services.wearable)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.wear.complications.data.source)
    implementation(libs.work.runtime.ktx)
    implementation(libs.wear.watchfacepush)
    implementation(libs.wear.tiles)
    implementation(libs.wear.protolayout)
    implementation(libs.wear.protolayout.expression)
    implementation(libs.concurrent.futures)
}

tasks.named("preBuild") { dependsOn(":watchface:packageWatchFacePush") }

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}
