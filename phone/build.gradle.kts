import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.android.application)
}

val releaseKeys = ReleaseSigning.load(rootDir)

android {
    namespace = "com.g3rww.glucoface"
    compileSdk = 37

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
    sourceSets.getByName("main").assets.directories.add(rootProject.layout.buildDirectory.dir("watchfacepush/phone-assets").get().asFile.path)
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
        // The phone finds the watch app by its capability (wear res/values/wear.xml). 2.9 shipped
        // without it (the resource shrinker dropped it): no updates, photo or Force update.
        val arsc = ZipFile(File(dir, "glucoface_wear.apk")).use { zip ->
            zip.getInputStream(zip.getEntry("resources.arsc")).readBytes()
        }
        check(String(arsc, Charsets.ISO_8859_1).contains("glucoface_watch_app") ||
            String(arsc, Charsets.UTF_16LE).contains("glucoface_watch_app")) {
            "The watch app APK lost android_wear_capabilities (glucoface_watch_app): keep it in wear/src/main/res/raw/glucoface_keep.xml"
        }
        File(dir, "glucoface_wear.version").writeText(versionCode)
    }
}
android.sourceSets.getByName("main").assets.directories.add(wearApkDir.get().asFile.path)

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
    testImplementation(libs.junit)
    testImplementation(libs.json)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}
