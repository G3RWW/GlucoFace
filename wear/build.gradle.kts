import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

val releaseKeys = ReleaseSigning.load(rootDir)

android {
    namespace = "com.g3rww.glucoface"
    compileSdk = 36

    defaultConfig {
        // Must match the phone app's applicationId (and signing key) for the Data Layer to connect.
        applicationId = "com.g3rww.glucoface"
        minSdk = 33 // Watch Face Push library minimum
        targetSdk = 35
        // One version for phone, watch app and face: gradle.properties.
        versionCode = providers.gradleProperty("glucoface.versionCode").get().toInt()
        versionName = providers.gradleProperty("glucoface.versionName").get()
    }

    signingConfigs {
        if (releaseKeys != null) create("glucoface") {
            storeFile = releaseKeys.storeFile
            storePassword = releaseKeys.storePassword
            keyAlias = releaseKeys.appAlias
            keyPassword = releaseKeys.storePassword
        }
    }

    buildTypes {
        // Same key as the phone app (Data Layer) and as the installed watch app (self-update,
        // see update/AppUpdater): the release key, or the Android Studio debug key without one.
        val signing = if (releaseKeys != null) signingConfigs.getByName("glucoface") else signingConfigs.getByName("debug")
        debug {
            signingConfig = signing
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signing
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
