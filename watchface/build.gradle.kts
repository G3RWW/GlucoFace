import com.android.build.api.artifact.SingleArtifact

plugins {
    alias(libs.plugins.android.application)
}

// Watch Face Push wants the face signed with a different key than the app that installs it.
// With a release keystore (buildSrc/ReleaseSigning.kt) that is its "watchface" key. Without one,
// a personal key is created once, outside the repository, in ~/.android/glucoface-watchface.jks.
// Keep whichever you use: faces already on the watch can only be updated with the same key.
val releaseKeys = ReleaseSigning.load(rootDir)
val faceKeystore = releaseKeys?.storeFile ?: File(System.getProperty("user.home"), ".android/glucoface-watchface.jks")
val faceKeyPassword = releaseKeys?.storePassword ?: "glucoface"
val faceKeyAlias = releaseKeys?.faceAlias ?: "watchface"
if (releaseKeys == null && !faceKeystore.exists()) {
    faceKeystore.parentFile.mkdirs()
    val keytool = File(System.getProperty("java.home"), "bin/" + if (System.getProperty("os.name").startsWith("Windows")) "keytool.exe" else "keytool")
    providers.exec {
        commandLine(
            keytool.absolutePath, "-genkeypair", "-noprompt",
            "-keystore", faceKeystore.absolutePath, "-storetype", "PKCS12",
            "-storepass", faceKeyPassword, "-keypass", faceKeyPassword,
            "-alias", "watchface", "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000",
            "-dname", "CN=GlucoFace Watch Face",
        )
    }.result.get().assertNormalExitValue()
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
        // One version for phone, watch app and face: gradle.properties.
        versionCode = providers.gradleProperty("glucoface.versionCode").get().toInt()
        versionName = providers.gradleProperty("glucoface.versionName").get()
    }

    signingConfigs {
        create("watchface") {
            storeFile = faceKeystore
            storePassword = faceKeyPassword
            keyAlias = faceKeyAlias
            keyPassword = faceKeyPassword
        }
    }

    buildTypes {
        release {
            // R8 on: the app's R class is the only "code" in this module, and without R8 it is
            // packaged as classes.dex. Watch Face Push rejects any APK containing code files.
            isMinifyEnabled = true
            // Never shrink resources: drawables are referenced only from res/raw/watchface.xml,
            // so the resource shrinker would think they are unused and strip them.
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("watchface")
        }
    }

    // Watch Face Push allows only AndroidManifest.xml, resources.arsc, res/** and META-INF/**.
    packaging {
        resources.excludes += listOf("kotlin/**", "DebugProbesKt.bin", "**/*.kotlin_builtins")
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
