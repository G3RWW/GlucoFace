import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.lang.reflect.Method
import java.net.URLClassLoader
import java.util.zip.ZipFile

/**
 * Validates the watch face APK with Google's Watch Face Push validator, which also issues the
 * validation token that the Watch Face Push API requires, and lays out the results for the apps
 * that carry the face:
 *
 *   phone-assets/glucoface_watchface.apk + glucoface_watchface_token.txt  (phone "Update watch face")
 *   phone-assets/glucoface_watchface_photo.txt  (APK entry of bg_photo, which the phone swaps for your photo)
 *   wear-assets/default_watchface.apk                                      (watch app's default face)
 *   wear-res/values/wf_token.xml                                           (its token, for the manifest)
 *
 * The validator runs in its own class loader so its dependencies can't clash with the Android
 * Gradle Plugin's.
 */
abstract class WatchFacePushPackageTask : DefaultTask() {

    /** AGP's APK output directory for the watch face variant. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val apkDirectory: DirectoryProperty

    @get:Classpath
    abstract val validatorClasspath: ConfigurableFileCollection

    /** Package name of the app that calls the Watch Face Push API (the watch app). */
    @get:Input
    abstract val marketplacePackage: Property<String>

    /** Escape hatch (-Pglucoface.skipWatchFacePush=true): build without a bundled face. */
    @get:Input
    abstract val skip: Property<Boolean>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun run() {
        val out = outputDirectory.get().asFile
        out.deleteRecursively()
        val phoneAssets = File(out, "phone-assets").apply { mkdirs() }
        val wearAssets = File(out, "wear-assets").apply { mkdirs() }
        val wearValues = File(out, "wear-res/values").apply { mkdirs() }

        if (skip.get()) {
            logger.warn("Watch Face Push packaging skipped: no watch face is bundled in the phone/watch apps.")
            writeTokenResource(wearValues, "")
            return
        }

        val apk = apkDirectory.get().asFile.listFiles { f -> f.extension == "apk" }?.singleOrNull()
            ?: throw GradleException("Expected exactly one watch face APK in ${apkDirectory.get().asFile}")

        checkApkContents(apk)
        checkNotTestOnly(apk)
        val token = validate(apk, marketplacePackage.get())

        apk.copyTo(File(phoneAssets, "glucoface_watchface.apk"))
        File(phoneAssets, "glucoface_watchface_token.txt").writeText(token)
        File(phoneAssets, "glucoface_watchface_photo.txt").writeText(photoEntry(apk))
        apk.copyTo(File(wearAssets, "default_watchface.apk"))
        writeTokenResource(wearValues, token)
        logger.lifecycle("Watch face validated for Watch Face Push (${apk.length() / 1024} KB).")
    }

    /**
     * Watch Face Push accepts only these entries. Checked here first so the error names the
     * offending files (the validator only says "APK contains files that are not allowed").
     */
    private fun checkApkContents(apk: File) {
        val notAllowed = ZipFile(apk).use { zip ->
            zip.entries().asSequence().map { it.name }.filterNot { name ->
                name == "AndroidManifest.xml" || name == "resources.arsc" ||
                    name.startsWith("res/") || name.startsWith("META-INF/")
            }.toList()
        }
        if (notAllowed.isNotEmpty()) {
            throw GradleException(
                "Watch face APK contains files Watch Face Push does not allow:\n" +
                    notAllowed.joinToString("\n") { "  - $it" } +
                    "\nOnly AndroidManifest.xml, resources.arsc, res/** and META-INF/** may be packaged " +
                    "(classes.dex: keep isMinifyEnabled = true for the watchface release build).",
            )
        }
    }

    /**
     * Android Studio's Run marks APKs android:testOnly="true", and Watch Face Push then fails on
     * the watch with INSTALL_FAILED_TEST_ONLY. The attribute name only appears in the binary
     * manifest's string pool when the attribute is set, so a byte search is enough.
     */
    private fun checkNotTestOnly(apk: File) {
        val manifest = ZipFile(apk).use { zip ->
            zip.getEntry("AndroidManifest.xml")?.let { entry -> zip.getInputStream(entry).use { it.readBytes() } }
        } ?: throw GradleException("${apk.name} has no AndroidManifest.xml")
        val needles = listOf(Charsets.UTF_16LE, Charsets.UTF_8).map { "testOnly".toByteArray(it) }
        if (needles.any { manifest.containsSequence(it) }) {
            throw GradleException(
                "The watch face APK is marked test-only (android:testOnly), so the watch would refuse it " +
                    "(INSTALL_FAILED_TEST_ONLY). Android Studio adds this mark when building from Run.\n" +
                    "Make sure gradle.properties contains android.injected.testOnly=false, or build once from " +
                    "a terminal: gradlew :watchface:packageWatchFacePush",
            )
        }
    }

    /**
     * The APK entry holding bg_photo, the only 449x449 PNG (release builds may shorten resource
     * paths, so it is found by its size, not its name). The phone app replaces it with your photo.
     */
    private fun photoEntry(apk: File): String {
        val matches = ZipFile(apk).use { zip ->
            zip.entries().asSequence().filter { it.name.startsWith("res/") && !it.isDirectory }.filter { entry ->
                val head = zip.getInputStream(entry).use { it.readNBytes(24) }
                head.size == 24 && head[1] == 'P'.code.toByte() && head[2] == 'N'.code.toByte() &&
                    int(head, 16) == PHOTO_SIZE && int(head, 20) == PHOTO_SIZE
            }.map { it.name }.toList()
        }
        return matches.singleOrNull()
            ?: throw GradleException("Expected one ${PHOTO_SIZE}x$PHOTO_SIZE PNG (bg_photo) in ${apk.name}, found: $matches")
    }

    private fun int(b: ByteArray, at: Int) =
        ((b[at].toInt() and 0xFF) shl 24) or ((b[at + 1].toInt() and 0xFF) shl 16) or
            ((b[at + 2].toInt() and 0xFF) shl 8) or (b[at + 3].toInt() and 0xFF)

    private companion object {
        const val PHOTO_SIZE = 449
    }

    private fun ByteArray.containsSequence(needle: ByteArray): Boolean {
        if (needle.isEmpty() || needle.size > size) return false
        outer@ for (i in 0..size - needle.size) {
            for (j in needle.indices) if (this[i + j] != needle[j]) continue@outer
            return true
        }
        return false
    }

    private fun writeTokenResource(dir: File, token: String) {
        File(dir, "wf_token.xml").writeText(
            """
            |<?xml version="1.0" encoding="utf-8"?>
            |<!-- Generated by WatchFacePushPackageTask. Do not edit. -->
            |<resources>
            |    <string name="default_wf_token" translatable="false">${escape(token)}</string>
            |</resources>
            |""".trimMargin(),
        )
    }

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("'", "\\'").replace("\"", "\\\"")

    /** DwfValidatorFactory.create().validate(apk, packageName), called reflectively. */
    private fun validate(apk: File, packageName: String): String {
        val urls = validatorClasspath.files.map { it.toURI().toURL() }.toTypedArray()
        URLClassLoader(urls, ClassLoader.getPlatformClassLoader()).use { loader ->
            // The validator finds its XML schema checker through the context class loader. Point
            // it at the validator's own Xerces (XSD 1.1), the one the phone app runs: with Gradle's
            // loader it got the JDK's and passed faces the phone then rejected (2.8.6–2.8.7).
            val thread = Thread.currentThread()
            val previous = thread.contextClassLoader
            thread.contextClassLoader = loader
            try {
                val factoryClass = loader.loadClass(
                    "com.google.android.wearable.watchface.validator.client.DwfValidatorFactory",
                )
                // Works whether create() is a Java static, @JvmStatic, or a Kotlin object member.
                val factory = runCatching { factoryClass.getField("INSTANCE").get(null) }.getOrNull()
                val validator = call(factory ?: factoryClass, "create")
                    ?: throw GradleException("Validator factory returned null")
                val result = call(validator, "validate", apk, packageName)
                    ?: throw GradleException("Validator returned no result for ${apk.name}")
                val failures = call(result, "failures") as Collection<*>
                if (failures.isNotEmpty()) {
                    throw GradleException(
                        "Watch face failed Watch Face Push validation (${failures.size} problem(s)):\n" +
                            failures.joinToString("\n") { "  - $it" } +
                            "\nFix watchface.xml, or build without a bundled face using -Pglucoface.skipWatchFacePush=true",
                    )
                }
                val token = call(result, "validationToken") as String
                if (token.isBlank()) throw GradleException("The validator returned no token for ${apk.name}")
                return token
            } finally {
                thread.contextClassLoader = previous
            }
        }
    }

    /** Invokes a public method by name and arity; [target] may be a Class for static calls. */
    private fun call(target: Any, name: String, vararg args: Any): Any? {
        val isStatic = target is Class<*>
        val type = if (isStatic) target as Class<*> else target.javaClass
        val method: Method = type.methods.firstOrNull { it.name == name && it.parameterCount == args.size }
            ?: throw GradleException("Validator API changed: ${type.name}.$name(${args.size} args) not found")
        method.isAccessible = true
        return method.invoke(if (isStatic) null else target, *args)
    }
}
