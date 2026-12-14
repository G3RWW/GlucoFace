import java.io.File
import java.util.Properties

/**
 * The release keystore: one file holding two keys.
 *   - appAlias  signs the phone app and the watch app. Both must use the same key, or the
 *               Data Layer won't connect them and the watch can't update its own app.
 *   - faceAlias signs the watch face. Watch Face Push requires a key different from the app's.
 * Updates only install over an APK signed with the same key, so never lose this file.
 *
 * Read from environment variables (GitHub Actions) or, on a PC, from keystore.properties in the
 * project root (git-ignored; tools/new-release-key.ps1 writes it):
 *
 *   storeFile=C:/Users/you/.android/glucoface-release.jks
 *   storePassword=...
 *   appKeyAlias=glucoface        (optional)
 *   faceKeyAlias=watchface       (optional)
 *
 * Without one, builds fall back to the Android Studio debug key (apps) and a personal key in
 * ~/.android (face), so a fresh checkout still builds.
 */
data class ReleaseKeys(val storeFile: File, val storePassword: String, val appAlias: String, val faceAlias: String)

object ReleaseSigning {
    fun load(rootDir: File, env: Map<String, String> = System.getenv()): ReleaseKeys? {
        val props = Properties()
        val file = File(rootDir, "keystore.properties")
        if (file.isFile) file.inputStream().use(props::load)
        fun value(envName: String, prop: String): String? =
            env[envName]?.takeIf { it.isNotBlank() } ?: props.getProperty(prop)?.trim()?.takeIf { it.isNotBlank() }

        val store = value("GLUCOFACE_KEYSTORE_FILE", "storeFile") ?: return null
        val password = value("GLUCOFACE_KEYSTORE_PASSWORD", "storePassword")
            ?: error("Release keystore set but no password (storePassword / GLUCOFACE_KEYSTORE_PASSWORD)")
        val storeFile = File(store).let { if (it.isAbsolute) it else File(rootDir, store) }
        check(storeFile.isFile) { "Release keystore not found: $storeFile (keystore.properties or GLUCOFACE_KEYSTORE_FILE)" }
        return ReleaseKeys(
            storeFile = storeFile,
            storePassword = password,
            appAlias = value("GLUCOFACE_APP_KEY_ALIAS", "appKeyAlias") ?: "glucoface",
            faceAlias = value("GLUCOFACE_FACE_KEY_ALIAS", "faceKeyAlias") ?: "watchface",
        )
    }
}
