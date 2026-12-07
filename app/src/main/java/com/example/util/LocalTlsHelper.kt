package com.example.util

import android.annotation.SuppressLint
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Calendar
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import javax.security.auth.x500.X500Principal

data class LocalTlsBundle(
    val sslContext: SSLContext,
    val sha256Fingerprint: String
)

/**
 * Generates and stores a genuine local self-signed RSA-2048 X.509 certificate inside
 * AndroidKeyStore so local LAN HTTPS traffic is encrypted without any external CA or cloud.
 */
object LocalTlsHelper {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "landrop_local_tls_v1"

    fun getOrCreateServerTls(): Result<LocalTlsBundle> = runCatching {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        if (!keyStore.containsAlias(KEY_ALIAS)) {
            generateSelfSignedCert()
            keyStore.load(null)
        }
        val cert = keyStore.getCertificate(KEY_ALIAS) as? X509Certificate
            ?: error("Sertifikat TLS lokal tidak tersedia")
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(keyStore, null)
        }
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(kmf.keyManagers, null, SecureRandom())
        }
        LocalTlsBundle(
            sslContext = sslContext,
            sha256Fingerprint = computeFingerprint(cert)
        )
    }

    fun getFingerprintOrNull(): String? {
        return runCatching {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            if (!keyStore.containsAlias(KEY_ALIAS)) {
                generateSelfSignedCert()
                keyStore.load(null)
            }
            val cert = keyStore.getCertificate(KEY_ALIAS) as? X509Certificate ?: return null
            computeFingerprint(cert)
        }.getOrNull()
    }

    private fun generateSelfSignedCert() {
        val now = Calendar.getInstance()
        val end = Calendar.getInstance().apply { add(Calendar.YEAR, 5) }
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY or
                KeyProperties.PURPOSE_DECRYPT or KeyProperties.PURPOSE_ENCRYPT
        )
            .setKeySize(2048)
            .setCertificateSubject(X500Principal("CN=LanDrop Local Peer, O=LanDrop P2P"))
            .setCertificateSerialNumber(BigInteger(64, SecureRandom()))
            .setCertificateNotBefore(now.time)
            .setCertificateNotAfter(end.time)
            .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512)
            .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1, KeyProperties.SIGNATURE_PADDING_RSA_PSS)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1)
            .build()

        val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, KEYSTORE_PROVIDER)
        kpg.initialize(spec)
        kpg.generateKeyPair()
    }

    private fun computeFingerprint(cert: X509Certificate): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        return digest.joinToString(":") { b -> "%02X".format(b) }
    }

    /**
     * Scoped SSLContext for direct peer-to-peer LAN HTTPS connections using self-signed certificates.
     */
    @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
    fun createLocalPeerClientTrust(): Pair<SSLContext, X509TrustManager> {
        val tm = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val ctx = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(tm), SecureRandom())
        }
        return ctx to tm
    }
}
