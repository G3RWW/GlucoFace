pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // JitPack, limited to: a dependency of Google's Watch Face Push validator (build time and
        // the phone's photo face), and LibADB + its SPAKE2 library (phone: install the watch app over Wi-Fi).
        maven("https://jitpack.io") {
            content {
                includeGroup("com.github.xgouchet")
                includeGroupByRegex("com\\.github\\.MuntashirAkon(\\..*)?")
            }
        }
    }
}

rootProject.name = "GlucoFace"

// :shared    - models, Nightscout client, formatting (used by phone + wear)
// :phone     - phone companion: xDrip broadcast receiver / Nightscout poller, settings UI
// :wear      - watch app: glucose complication data source, receives data from phone
// :watchface - Watch Face Format (WFF) face, resource-only, rendered by the system
include(":shared", ":phone", ":wear", ":watchface")
