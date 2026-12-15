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
        // Must match the wear app's applicationId (and signing key) for the Data Layer to connect.
        applicationId = "com.g3rww.glucoface"
        minSdk = 29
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
        // Debug builds use the release key too (when there is one): the phone app and the watch
        // app must share a key, and the watch app always comes from a release build.
        val signing = if (releaseKeys != null) signingConfigs.getByName("glucoface") else signingConfigs.getByName("debug")
        debug {
            signingConfig = signing
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signing
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // BouncyCastle jars each carry this file; only one may go in the APK.
    packaging {
        resources.excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
    }

    // Validated watch face + token from :watchface:packageWatchFacePush ("Update watch face").
    sourceSets.getByName("main").assets.srcDir(rootProject.layout.buildDirectory.dir("watchfacepush/phone-assets").get().asFile)
}

// The watch app (release build, same key as this app) travels inside the phone app, so updating
// the phone app also updates the watch (sync/AutoUpdater + wear/update/AppUpdater).
val wearApkDir = layout.buildDirectory.dir("generated/wearApk")
val wearVersionCode = providers.gradleProperty("glucoface.versionCode")
val bundleWearApk = tasks.register<Sync>("bundleWearApk") {
    dependsOn(":wear:assembleRelease")
    from(rootProject.file("wear/build/outputs/apk/release")) {
        include("*.apk")
        rename { "glucoface_wear.apk" }
    }
    into(wearApkDir)
    val versionCode = wearVersionCode.get()
    inputs.property("versionCode", versionCode)
    // Fail the build instead of shipping a phone app that silently can't update the watch app,
    // and write the version next to the APK so the phone doesn't have to parse the APK for it.
    doLast {
        val dir = wearApkDir.get().asFile
        check(File(dir, "glucoface_wear.apk").isFile) {
            "No watch app APK in wear/build/outputs/apk/release: run .\\gradlew :wear:assembleRelease and check its errors"
        }
        File(dir, "glucoface_wear.version").writeText(versionCode)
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
    // Watch app first install over Wireless debugging (install/): ADB client, TLS 1.3, certificate.
    implementation(libs.libadb)
    implementation(libs.conscrypt.android)
    implementation(libs.bouncycastle.pkix)
    implementation(libs.bouncycastle.prov)
    // Watch face with your photo (sync/FacePhotoBuilder): sign it and get its install token here.
    implementation(libs.apksig)
    implementation(libs.wff.validator.push.android)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}
