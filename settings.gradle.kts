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
    }
}

rootProject.name = "GlucoFace"

// :shared    - models, Nightscout client, formatting (used by phone + wear)
// :phone     - phone companion: xDrip broadcast receiver / Nightscout poller, settings UI
// :wear      - watch app: glucose complication data source, receives data from phone
// :watchface - Watch Face Format (WFF) face, resource-only, rendered by the system
include(":shared", ":phone", ":wear", ":watchface")
