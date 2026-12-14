package com.g3rww.glucoface.install

import android.content.Context
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date

/**
 * This phone as an ADB client of the watch (like a PC running `adb`), used once to install the
 * watch app over the watch's Wireless debugging. Its key is kept in app storage so the watch
 * remembers it after pairing; it is useless to anything but the watch the user paired with.
 */
class WatchAdb private constructor(private val key: PrivateKey, private val cert: Certificate) : AbsAdbConnectionManager() {

    init {
        setApi(WEAR_OS_API)
    }

    override fun getPrivateKey(): PrivateKey = key
    override fun getCertificate(): Certificate = cert
    override fun getDeviceName(): String = "GlucoFace phone app"

    companion object {
        /** Protocol level of the watch's adbd; anything from Android 11 on speaks Wireless debugging. */
        private const val WEAR_OS_API = 33

        @Volatile private var instance: WatchAdb? = null

        fun get(context: Context): WatchAdb = instance ?: synchronized(this) {
            instance ?: load(context.applicationContext).also { instance = it }
        }

        private fun load(context: Context): WatchAdb {
            val dir = File(context.filesDir, "adb").apply { mkdirs() }
            val keyFile = File(dir, "key.pk8")
            val certFile = File(dir, "cert.der")
            if (keyFile.isFile && certFile.isFile) {
                runCatching {
                    val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
                    val cert = certFile.inputStream().use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
                    return WatchAdb(key, cert)
                }
            }
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val now = Date()
            val name = X500Name("CN=GlucoFace")
            val holder = JcaX509v3CertificateBuilder(
                name, BigInteger.valueOf(now.time), now, Date(now.time + 20L * 365 * 24 * 3600 * 1000), name, pair.public,
            ).build(JcaContentSignerBuilder("SHA256withRSA").build(pair.private))
            val cert = JcaX509CertificateConverter().getCertificate(holder)
            keyFile.writeBytes(pair.private.encoded)
            certFile.writeBytes(cert.encoded)
            return WatchAdb(pair.private, cert)
        }
    }
}
