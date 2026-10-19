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
        versionCode = 3
        versionName = "1.2"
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
    buildFeatures {
        viewBinding = true
    }

    // Validated watch face + token from :watchface:packageWatchFacePush ("Update watch face").
    sourceSets.getByName("main").assets.srcDir(rootProject.layout.buildDirectory.dir("watchfacepush/phone-assets").get().asFile)
}

tasks.named("preBuild") { dependsOn(":watchface:packageWatchFacePush") }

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
