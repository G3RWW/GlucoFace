package com.g3rww.glucoface.sync

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.android.apksig.ApkSigner
import com.g3rww.glucoface.shared.FaceStyle
import com.g3rww.glucoface.shared.PrefsStore
import com.google.android.wearable.watchface.validator.client.DwfValidatorFactory
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Builds the watch face with your photo inside, the way watch face store apps do it:
 *
 *  1. take the face APK this app carries,
 *  2. swap its bg_photo image (the face's default background photo) for your photo,
 *  3. sign it with a key made on this phone (the face's build key never leaves the build),
 *  4. run Google's Watch Face Push validator here, which issues the install token.
 *
 * Only done when the photo changes or the face is updated; the look (colours, clock, hands)
 * still travels with each reading, so style changes stay instant.
 */
object FacePhotoBuilder {

    private const val APK_ASSET = "glucoface_watchface.apk"
    private const val ENTRY_ASSET = "glucoface_watchface_photo.txt"
    private const val MARKETPLACE_PACKAGE = "com.g3rww.glucoface"
    /** bg_photo's size in the face (the build finds the entry by it). */
    private const val SIZE = 449

    class Built(val apk: File, val token: String, val stamp: Long)

    /** Identifies a photo: changes whenever the photo does, never 0. */
    fun stamp(context: Context): Long {
        val file = WearSync.photoFile(context)
        if (file.length() <= 0) return 0L
        val crc = CRC32().apply { update(file.readBytes()) }.value
        return (crc shl 8) or 1L
    }

    /** The photo the face should show now: only with the "My photo" background. */
    fun wantedStamp(context: Context): Long =
        if (PrefsStore(context).faceStyle().background == FaceStyle.BACKGROUND_PHOTO) stamp(context) else 0L

    /** Blocking (a few seconds: decode, zip, sign, validate); call off the main thread. */
    fun build(context: Context): Built {
        val photo = WearSync.photoFile(context)
        if (photo.length() <= 0) throw IOException("No photo picked")
        val stamp = stamp(context)
        val entry = context.assets.open(ENTRY_ASSET).use { it.readBytes() }.decodeToString().trim()
        val dir = File(context.cacheDir, "face_build").apply { deleteRecursively(); mkdirs() }
        val stock = File(dir, "stock.apk")
        context.assets.open(APK_ASSET).use { input -> stock.outputStream().use { input.copyTo(it) } }

        val unsigned = File(dir, "unsigned.apk")
        replaceEntry(stock, unsigned, entry, photoPng(photo))
        val signed = File(dir, "glucoface_photo.apk")
        val (key, cert) = signingKey(context)
        ApkSigner.Builder(listOf(ApkSigner.SignerConfig.Builder("GLUCOFACE", key, listOf(cert)).build()))
            .setInputApk(unsigned)
            .setOutputApk(signed)
            .setMinSdkVersion(33)
            .setV1SigningEnabled(false)
            .setV2SigningEnabled(true)
            .build()
            .sign()
        stock.delete()
        unsigned.delete()

        val result = DwfValidatorFactory.create().validate(signed, MARKETPLACE_PACKAGE)
        val failures = result.failures()
        if (failures.isNotEmpty()) {
            throw IOException("Watch face with photo failed validation: " + failures.joinToString { it.toString() })
        }
        val token = result.validationToken()
        if (token.isNullOrBlank()) throw IOException("The validator issued no token")
        return Built(signed, token, stamp)
    }

    /** The photo as a SIZE x SIZE PNG (centre crop; the phone stores it square already). */
    private fun photoPng(file: File): ByteArray {
        val decoded = BitmapFactory.decodeFile(file.path) ?: throw IOException("Couldn't read the photo")
        val side = minOf(decoded.width, decoded.height)
        val square = Bitmap.createBitmap(decoded, (decoded.width - side) / 2, (decoded.height - side) / 2, side, side)
        val scaled = Bitmap.createScaledBitmap(square, SIZE, SIZE, true)
        return ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
    }

    /**
     * Copies the APK with one entry replaced, leaving out the old signature (META-INF). Stored
     * entries start on a 4-byte boundary (like zipalign), as Android expects for resources.arsc.
     */
    internal fun replaceEntry(source: File, target: File, name: String, bytes: ByteArray) {
        var replaced = false
        ZipFile(source).use { zip ->
            val counted = CountingStream(target.outputStream().buffered())
            ZipOutputStream(counted).use { out ->
                for (old in zip.entries()) {
                    if (old.isDirectory || old.name.startsWith("META-INF/")) continue
                    val data = if (old.name == name) bytes.also { replaced = true } else zip.getInputStream(old).use { it.readBytes() }
                    val entry = ZipEntry(old.name)
                    entry.time = old.time
                    if (old.method == ZipEntry.STORED) {
                        entry.method = ZipEntry.STORED
                        entry.size = data.size.toLong()
                        entry.compressedSize = data.size.toLong()
                        entry.crc = CRC32().apply { update(data) }.value
                        // Local header: 30 bytes + name + extra, then the data.
                        val start = counted.count + 30 + old.name.toByteArray().size
                        val pad = ((4 - start % 4) % 4).toInt()
                        if (pad > 0) entry.extra = ByteArray(pad)
                    } else {
                        entry.method = ZipEntry.DEFLATED
                    }
                    out.putNextEntry(entry)
                    out.write(data)
                    out.closeEntry()
                }
            }
        }
        if (!replaced) throw IOException("The face has no $name to put the photo in")
    }

    private class CountingStream(private val sink: java.io.OutputStream) : java.io.FilterOutputStream(sink) {
        var count = 0L
        override fun write(b: Int) { sink.write(b); count++ }
        override fun write(b: ByteArray, off: Int, len: Int) { sink.write(b, off, len); count += len }
    }

    /**
     * This phone's face signing key, made once and kept in the app's private files. Faces
     * signed with it update each other in place; the first one replaces a stock face by
     * reinstalling it (the watch app handles that).
     */
    private fun signingKey(context: Context): Pair<PrivateKey, X509Certificate> {
        val dir = File(context.filesDir, "face_key").apply { mkdirs() }
        val keyFile = File(dir, "key.pk8")
        val certFile = File(dir, "cert.der")
        if (keyFile.isFile && certFile.isFile) {
            runCatching {
                val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
                val cert = certFile.inputStream().use {
                    CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate
                }
                return key to cert
            }
        }
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val now = Date()
        val name = X500Name("CN=GlucoFace watch face (this phone)")
        val holder = JcaX509v3CertificateBuilder(
            name, BigInteger.valueOf(now.time), now, Date(now.time + 30L * 365 * 24 * 3600 * 1000), name, pair.public,
        ).build(JcaContentSignerBuilder("SHA256withRSA").build(pair.private))
        val cert = JcaX509CertificateConverter().getCertificate(holder)
        keyFile.writeBytes(pair.private.encoded)
        certFile.writeBytes(cert.encoded)
        return pair.private to cert
    }
}
