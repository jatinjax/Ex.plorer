package com.example.data

import android.content.Context
import android.util.Base64
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.math.BigInteger
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.Socket
import java.net.SocketAddress
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

data class LocalSendTlsIdentity(
    val certificate: X509Certificate,
    val fingerprint: String,
    val serverSslContext: SSLContext
)

object LocalSendTlsHelper {
    private const val KEYSTORE_FILE_NAME = ".localsend_tls.p12"
    private const val KEY_ALIAS = "localsend"
    private val KEYSTORE_PASSWORD = charArrayOf('l', 's', '_', 'e', 'x', 'p', 'l', 'o', 'r', 'e', 'r', '2')

    private val platformTrustManager: X509TrustManager? by lazy {
        runCatching {
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            tmf.init(null as KeyStore?)
            tmf.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull()
        }.getOrNull()
    }

    fun loadOrCreateIdentity(context: Context): LocalSendTlsIdentity? {
        val ksFile = File(context.filesDir, KEYSTORE_FILE_NAME)
        val loaded = runCatching {
            if (ksFile.exists() && ksFile.length() > 0L) {
                val ks = KeyStore.getInstance("PKCS12")
                FileInputStream(ksFile).use { ks.load(it, KEYSTORE_PASSWORD) }
                val cert = ks.getCertificate(KEY_ALIAS) as? X509Certificate
                if (cert != null && runCatching { cert.checkValidity() }.isSuccess) {
                    buildIdentityFromKeyStore(ks, cert)
                } else {
                    null
                }
            } else {
                null
            }
        }.getOrNull()
        if (loaded != null) return loaded

        return runCatching {
            val keyPair = KeyPairGenerator.getInstance("RSA").apply {
                initialize(2048, SecureRandom())
            }.generateKeyPair()
            val cert = generateSelfSignedX509(keyPair)
            val ks = KeyStore.getInstance("PKCS12").apply {
                load(null, null)
                setKeyEntry(KEY_ALIAS, keyPair.private, KEYSTORE_PASSWORD, arrayOf(cert))
            }
            runCatching {
                FileOutputStream(ksFile).use { ks.store(it, KEYSTORE_PASSWORD) }
            }
            buildIdentityFromKeyStore(ks, cert)
        }.getOrNull()
    }

    private fun buildIdentityFromKeyStore(ks: KeyStore, cert: X509Certificate): LocalSendTlsIdentity {
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(ks, KEYSTORE_PASSWORD)
        }
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(kmf.keyManagers, null, SecureRandom())
        }
        val fp = sha256Hex(cert.encoded)
        return LocalSendTlsIdentity(
            certificate = cert,
            fingerprint = fp,
            serverSslContext = sslContext
        )
    }

    /**
     * Wraps an accepted TCP socket as a server-side TLS [SSLSocket] after peeking the first byte
     * to detect TLS ClientHello (0x16), compatible with Android API 24+ and JVM tests.
     */
    fun upgradeAcceptedSocketToTls(
        identity: LocalSendTlsIdentity,
        rawSocket: Socket,
        firstByte: Int
    ): SSLSocket {
        val prefixed = PrefixedSocket(rawSocket, byteArrayOf(firstByte.toByte()))
        val host = rawSocket.inetAddress?.hostAddress ?: "127.0.0.1"
        val port = rawSocket.port.coerceAtLeast(1)
        val sslSocket = identity.serverSslContext.socketFactory.createSocket(
            prefixed,
            host,
            port,
            true
        ) as SSLSocket
        sslSocket.useClientMode = false
        sslSocket.needClientAuth = false
        sslSocket.wantClientAuth = false
        sslSocket.soTimeout = rawSocket.soTimeout
        sslSocket.startHandshake()
        return sslSocket
    }

    /**
     * Builds a peer-scoped TLS [SSLContext] using certificate validation and LocalSend SHA-256
     * fingerprint pinning rather than an unvalidated trust-all manager.
     */
    fun createPeerSslContext(expectedFingerprint: String?): SSLContext {
        val normalizedExpected = expectedFingerprint?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() }
        val peerTrustManager = LocalSendPeerTrustManager(normalizedExpected, platformTrustManager)
        return SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(peerTrustManager), SecureRandom())
        }
    }

    fun createPeerHostnameVerifier(expectedHost: String): HostnameVerifier {
        return HostnameVerifier { hostname, session ->
            if (!session.isValid) return@HostnameVerifier false
            val peerCert = runCatching { session.peerCertificates.firstOrNull() as? X509Certificate }.getOrNull()
                ?: return@HostnameVerifier false
            if (runCatching { peerCert.checkValidity() }.isFailure) return@HostnameVerifier false
            hostname.equals(expectedHost, ignoreCase = true) && isLanOrDirectIpHost(hostname)
        }
    }

    fun isLanOrDirectIpHost(host: String): Boolean {
        if (host.isBlank()) return false
        return runCatching {
            val addr = InetAddress.getByName(host)
            if (addr.isSiteLocalAddress || addr.isLinkLocalAddress || addr.isLoopbackAddress) {
                return@runCatching true
            }
            when (addr) {
                is Inet4Address -> {
                    val b = addr.address
                    val b0 = b[0].toInt() and 0xFF
                    val b1 = b[1].toInt() and 0xFF
                    // RFC 6598 CGNAT / Tailscale / mobile hotspot ranges (100.64.0.0/10)
                    (b0 == 100 && b1 in 64..127)
                }
                is Inet6Address -> {
                    val b0 = addr.address[0].toInt() and 0xFF
                    // RFC 4193 Unique Local IPv6 (fc00::/7)
                    (b0 and 0xFE) == 0xFC
                }
                else -> false
            }
        }.getOrDefault(false)
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format(Locale.US, "%02x", b.toInt() and 0xFF))
        }
        return sb.toString()
    }

    private fun toPem(derBytes: ByteArray): String {
        val b64 = Base64.encodeToString(derBytes, Base64.NO_WRAP)
        val chunked = b64.chunked(64).joinToString("\n")
        return "-----BEGIN CERTIFICATE-----\n$chunked\n-----END CERTIFICATE-----\n"
    }

    private fun isHexSha256(value: String): Boolean {
        return value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' }
    }

    /**
     * Validates LocalSend peer TLS certificates:
     * 1. Rejects empty chains and expired/not-yet-valid certificates.
     * 2. Verifies cryptographic integrity via platform CA trust or self-signed signature verification.
     * 3. When a 64-char SHA-256 peer fingerprint was learned during discovery, enforces fingerprint pinning
     *    (supporting both DER and PEM SHA-256 formats used across LocalSend v2 clients).
     */
    private class LocalSendPeerTrustManager(
        private val expectedFingerprint: String?,
        private val fallbackPlatformTrust: X509TrustManager?
    ) : X509TrustManager {

        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            if (chain.isNullOrEmpty()) throw CertificateException("Empty client certificate chain")
            val platform = fallbackPlatformTrust
                ?: throw CertificateException("Platform TrustManager unavailable")
            platform.checkClientTrusted(chain, authType)
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            if (chain.isNullOrEmpty()) {
                throw CertificateException("Peer presented an empty TLS certificate chain")
            }
            val leaf = chain[0]
            // 1. Always enforce temporal validity
            leaf.checkValidity()

            // 2. Always verify cryptographic signature (either CA-signed or valid self-signed)
            val platformOk = runCatching {
                fallbackPlatformTrust?.checkServerTrusted(chain, authType)
                fallbackPlatformTrust != null
            }.getOrDefault(false)

            if (!platformOk) {
                try {
                    leaf.verify(leaf.publicKey)
                } catch (e: Exception) {
                    throw CertificateException("Peer TLS certificate failed signature verification", e)
                }
            }

            // 3. Enforce LocalSend SHA-256 fingerprint pinning when the peer advertised a SHA-256 fingerprint
            if (expectedFingerprint != null && isHexSha256(expectedFingerprint)) {
                val derFp = sha256Hex(leaf.encoded)
                val pemFp = sha256Hex(toPem(leaf.encoded).toByteArray(Charsets.UTF_8))
                val pemNoTrailFp = sha256Hex(toPem(leaf.encoded).trimEnd('\n').toByteArray(Charsets.UTF_8))
                if (derFp != expectedFingerprint && pemFp != expectedFingerprint && pemNoTrailFp != expectedFingerprint) {
                    throw CertificateException("LocalSend peer certificate fingerprint mismatch")
                }
            }
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> {
            return fallbackPlatformTrust?.acceptedIssuers ?: emptyArray()
        }
    }

    private class PrefixedSocket(
        private val delegate: Socket,
        prefix: ByteArray
    ) : Socket() {
        private val combinedInput: InputStream = PushbackInputStream(
            delegate.getInputStream(),
            prefix.size.coerceAtLeast(1)
        ).apply { unread(prefix) }

        override fun getInputStream(): InputStream = combinedInput
        override fun getOutputStream(): OutputStream = delegate.getOutputStream()
        override fun getInetAddress(): InetAddress? = delegate.inetAddress
        override fun getLocalAddress(): InetAddress = delegate.localAddress
        override fun getPort(): Int = delegate.port
        override fun getLocalPort(): Int = delegate.localPort
        override fun getRemoteSocketAddress(): SocketAddress? = delegate.remoteSocketAddress
        override fun getLocalSocketAddress(): SocketAddress? = delegate.localSocketAddress
        override fun isConnected(): Boolean = delegate.isConnected
        override fun isBound(): Boolean = delegate.isBound
        override fun isClosed(): Boolean = delegate.isClosed
        override fun isInputShutdown(): Boolean = delegate.isInputShutdown
        override fun isOutputShutdown(): Boolean = delegate.isOutputShutdown
        override fun getSoTimeout(): Int = delegate.soTimeout
        override fun setSoTimeout(timeout: Int) { delegate.soTimeout = timeout }
        override fun getTcpNoDelay(): Boolean = delegate.tcpNoDelay
        override fun setTcpNoDelay(on: Boolean) { delegate.tcpNoDelay = on }
        override fun getKeepAlive(): Boolean = delegate.keepAlive
        override fun setKeepAlive(on: Boolean) { delegate.keepAlive = on }
        override fun shutdownInput() = delegate.shutdownInput()
        override fun shutdownOutput() = delegate.shutdownOutput()
        override fun close() = delegate.close()
    }

    // ---- Pure-Kotlin X.509 v3 Self-Signed Certificate Builder (DER) ----

    private fun generateSelfSignedX509(keyPair: KeyPair): X509Certificate {
        val nowMs = System.currentTimeMillis()
        val notBefore = Date(nowMs - 24L * 60L * 60L * 1000L)
        val notAfter = Date(nowMs + 10L * 365L * 24L * 60L * 60L * 1000L)

        val serial = BigInteger(63, SecureRandom()).abs().max(BigInteger.ONE)
        val sigAlgId = derSequence(
            derOid(intArrayOf(1, 2, 840, 113549, 1, 1, 11)), // sha256WithRSAEncryption
            derNull()
        )
        val dn = buildCommonNameDn("LocalSend User")
        val validity = derSequence(
            derUtcTime(notBefore),
            derUtcTime(notAfter)
        )
        val version = derContextExplicit(0, derInteger(BigInteger.valueOf(2))) // X.509 v3

        val tbsCert = derSequence(
            version,
            derInteger(serial),
            sigAlgId,
            dn, // issuer
            validity,
            dn, // subject
            keyPair.public.encoded // SubjectPublicKeyInfo (already DER)
        )

        val signatureBytes = Signature.getInstance("SHA256withRSA").run {
            initSign(keyPair.private)
            update(tbsCert)
            sign()
        }

        val fullCertDer = derSequence(
            tbsCert,
            sigAlgId,
            derBitString(signatureBytes)
        )

        val cf = CertificateFactory.getInstance("X.509")
        return cf.generateCertificate(ByteArrayInputStream(fullCertDer)) as X509Certificate
    }

    private fun buildCommonNameDn(cn: String): ByteArray {
        val cnBytes = cn.toByteArray(Charsets.UTF_8)
        val attrTypeAndValue = derSequence(
            derOid(intArrayOf(2, 5, 4, 3)), // commonName
            derTlv(0x0C, cnBytes) // UTF8String
        )
        val rdn = derTlv(0x31, attrTypeAndValue) // SET
        return derSequence(rdn)
    }

    private fun derUtcTime(date: Date): ByteArray {
        val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return derTlv(0x17, fmt.format(date).toByteArray(Charsets.US_ASCII))
    }

    private fun derInteger(value: BigInteger): ByteArray = derTlv(0x02, value.toByteArray())

    private fun derNull(): ByteArray = byteArrayOf(0x05, 0x00)

    private fun derBitString(bytes: ByteArray): ByteArray {
        val payload = ByteArray(bytes.size + 1)
        payload[0] = 0x00 // 0 unused bits
        System.arraycopy(bytes, 0, payload, 1, bytes.size)
        return derTlv(0x03, payload)
    }

    private fun derContextExplicit(tagNum: Int, content: ByteArray): ByteArray {
        return derTlv(0xA0 or (tagNum and 0x1F), content)
    }

    private fun derSequence(vararg parts: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        parts.forEach { out.write(it) }
        return derTlv(0x30, out.toByteArray())
    }

    private fun derOid(arcs: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(arcs[0] * 40 + arcs[1])
        for (i in 2 until arcs.size) {
            var v = arcs[i]
            val stack = IntArray(6)
            var len = 0
            stack[len++] = v and 0x7F
            v = v ushr 7
            while (v > 0) {
                stack[len++] = (v and 0x7F) or 0x80
                v = v ushr 7
            }
            for (j in len - 1 downTo 0) {
                out.write(stack[j])
            }
        }
        return derTlv(0x06, out.toByteArray())
    }

    private fun derTlv(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        val len = content.size
        when {
            len < 0x80 -> out.write(len)
            len <= 0xFF -> {
                out.write(0x81)
                out.write(len)
            }
            len <= 0xFFFF -> {
                out.write(0x82)
                out.write((len ushr 8) and 0xFF)
                out.write(len and 0xFF)
            }
            else -> {
                out.write(0x83)
                out.write((len ushr 16) and 0xFF)
                out.write((len ushr 8) and 0xFF)
                out.write(len and 0xFF)
            }
        }
        out.write(content)
        return out.toByteArray()
    }
}
