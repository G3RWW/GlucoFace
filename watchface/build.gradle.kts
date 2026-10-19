import com.android.build.api.artifact.SingleArtifact

plugins {
    alias(libs.plugins.android.application)
}

// Watch Face Format face: resources only, no code. The system renders watchface.xml.
//
// It is delivered with Watch Face Push: the phone app carries the validated APK and sends it to
// the GlucoFace watch app, which installs/updates it. Watch Face Push requires the package name
// to be "<watch app package>.watchfacepush.<name>".
android {
    namespace = "com.g3rww.glucoface.watchface"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.g3rww.glucoface.watchfacepush.glucoface"
        minSdk = 33 // Watch Face Push minimum. Galaxy Watch8 runs Wear OS 6 (API 36).
        targetSdk = 35
        // Bump for every face change: the watch only installs a higher versionCode.
        versionCode = 4
        versionName = "1.3"
    }

    buildTypes {
        release {
            // Never shrink: drawables are referenced only from res/raw/watchface.xml,
            // so the resource shrinker would think they are unused and strip them.
            isMinifyEnabled = false
            isShrinkResources = false
            // Personal builds: sign with the debug key. Google recommends a separate key for
            // pushed faces when publishing; swap in your own signingConfig if you do.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}

val wffValidator: Configuration by configurations.creating

dependencies {
    wffValidator(libs.wff.validator.push)
}

// :watchface:packageWatchFacePush validates the release APK and writes it, with its validation
// token, to build/watchfacepush/ for the phone and wear apps (see buildSrc).
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        tasks.register<WatchFacePushPackageTask>("packageWatchFacePush") {
            apkDirectory.set(variant.artifacts.get(SingleArtifact.APK))
            validatorClasspath.from(wffValidator)
            marketplacePackage.set("com.g3rww.glucoface")
            skip.set(providers.gradleProperty("glucoface.skipWatchFacePush").map { it.toBoolean() }.orElse(false))
            outputDirectory.set(rootProject.layout.buildDirectory.dir("watchfacepush"))
        }
    }
}
