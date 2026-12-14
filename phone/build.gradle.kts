import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.g3rww.glucoface"
    compileSdk = 36

    defaultConfig {
        // Must match the wear app's applicationId (and signing key) for the Data Layer to connect.
        applicationId = "com.g3rww.glucoface"
        minSdk = 29
        targetSdk = 35
        versionCode = 16
        versionName = "2.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Validated watch face + token from :watchface:packageWatchFacePush ("Update watch face").
    sourceSets.getByName("main").assets.srcDir(rootProject.layout.buildDirectory.dir("watchfacepush/phone-assets").get().asFile)
}

// The watch app (release, signed with the debug key) travels inside the phone app, so updating
// the phone app also updates the watch (sync/AutoUpdater + wear/update/AppUpdater).
val wearApkDir = layout.buildDirectory.dir("generated/wearApk")
val wearBuildScript = rootProject.file("wear/build.gradle.kts")
val bundleWearApk = tasks.register<Sync>("bundleWearApk") {
    dependsOn(":wear:assembleRelease")
    from(rootProject.file("wear/build/outputs/apk/release")) {
        include("*.apk")
        rename { "glucoface_wear.apk" }
    }
    into(wearApkDir)
    inputs.file(wearBuildScript)
    // Fail the build instead of shipping a phone app that silently can't update the watch app,
    // and write the version next to the APK so the phone doesn't have to parse the APK for it.
    doLast {
        val dir = wearApkDir.get().asFile
        check(File(dir, "glucoface_wear.apk").isFile) {
            "No watch app APK in wear/build/outputs/apk/release: run .\\gradlew :wear:assembleRelease and check its errors"
        }
        val code = Regex("""versionCode\s*=\s*(\d+)""").find(wearBuildScript.readText())?.groupValues?.get(1)
            ?: error("versionCode not found in wear/build.gradle.kts")
        File(dir, "glucoface_wear.version").writeText(code)
    }
}
android.sourceSets.getByName("main").assets.srcDir(wearApkDir.get().asFile)

tasks.named("preBuild") {
    dependsOn(":watchface:packageWatchFacePush")
    dependsOn(bundleWearApk)
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.play.services.wearable)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}
