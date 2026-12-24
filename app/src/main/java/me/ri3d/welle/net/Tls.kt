package me.ri3d.welle.net

import android.os.Build
import android.util.Log
import org.conscrypt.Conscrypt
import java.io.IOException
import java.io.InputStream
import java.net.Socket
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.Provider
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Encrypted connections on every Android. Below 5.0 the system only speaks what servers no longer accept, so
 * Conscrypt does it there. Below 8.0 the system does not know the authorities of today, so those in [roots],
 * a PEM file, count there as well.
 */
internal class Tls(private val roots: () -> InputStream) {
    private val conscrypt: Provider? by lazy {
        if (Build.VERSION.SDK_INT >= 21) null else try {
            Conscrypt.newProvider()
        } catch (e: LinkageError) {
            Log.w("Welle", "No Conscrypt, so only the TLS of the system: $e")
            null
        }
    }

    private val reader: CertificateFactory by lazy {
        conscrypt?.let { CertificateFactory.getInstance("X.509", it) } ?: CertificateFactory.getInstance("X.509")
    }

    private val sockets: SSLSocketFactory by lazy {
        val context = conscrypt?.let { SSLContext.getInstance("TLS", it) } ?: SSLContext.getInstance("TLS")
        val system = lazy { trusting(null) }
        val brought = lazy { trusting(read()) }
        val trust = when {
            Build.VERSION.SDK_INT >= 26 -> null
            Build.VERSION.SDK_INT >= 21 -> Trust(system, brought)
            // On Android 4 the certificates of most servers lead to an authority the system has never heard of.
            else -> Trust(brought, system)
        }
        context.init(null, trust?.let { arrayOf<TrustManager>(it) }, null)
        context.socketFactory
    }

    /** Takes a while the first time. */
    @Throws(IOException::class)
    fun prepare() = guarded { sockets }

    /** Puts encryption around a connection. Nothing is sent before [greet]. */
    fun around(socket: Socket, host: String, port: Int): SSLSocket {
        val secure = sockets.createSocket(socket, host, port, true) as SSLSocket
        if (conscrypt != null) secure.enabledProtocols = arrayOf("TLSv1.2", "TLSv1.3")
        else if (Build.VERSION.SDK_INT < 21) secure.enabledProtocols = secure.supportedProtocols.filter { it.startsWith("TLS") }.toTypedArray()
        if (Build.VERSION.SDK_INT < 24) {
            // A server with several names wants to know which one is meant, and tickets make the next greeting short.
            set(secure, "setHostname", String::class.java, host)
            set(secure, "setUseSessionTickets", Boolean::class.javaPrimitiveType!!, true)
        }
        return secure
    }

    /** Agrees on the keys and makes sure that this is the right server. */
    @Throws(IOException::class)
    fun greet(socket: SSLSocket, host: String) {
        socket.startHandshake()
        if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, socket.session)) {
            throw SSLPeerUnverifiedException("The certificate is not for $host")
        }
    }

    /** Before Android 7 all kinds of TLS sockets have these methods, but no common class that shows them. */
    private fun set(socket: SSLSocket, method: String, type: Class<*>, value: Any) {
        try {
            socket.javaClass.getMethod(method, type).invoke(socket, value)
        } catch (e: Exception) {
            Log.w("Welle", "No $method for TLS: $e")
        }
    }

    /** The system's judgement of certificates, by its own authorities or by those in [store]. */
    private fun trusting(store: KeyStore?): X509TrustManager {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(store)
        return factory.trustManagers.first { it is X509TrustManager } as X509TrustManager
    }

    private fun read(): KeyStore {
        val store = KeyStore.getInstance(KeyStore.getDefaultType())
        store.load(null, null)
        val input = roots().buffered()
        try {
            reader.generateCertificates(input).forEachIndexed { i, root -> store.setCertificateEntry("root$i", root) }
        } finally {
            input.close()
        }
        return store
    }

    private fun <T> guarded(work: () -> T): T = try {
        work()
    } catch (e: GeneralSecurityException) {
        throw IOException(e)
    }

    /** Trusts a server when one of several sets of authorities does. A set is not loaded before it is needed. */
    private inner class Trust(private vararg val sets: Lazy<X509TrustManager>) : X509TrustManager {
        override fun checkServerTrusted(chain: Array<X509Certificate>, kind: String) {
            // Android 4 reads certificates so that checking a signature takes a second on a slow device. With
            // those that Conscrypt read it takes a few milliseconds.
            val certificates = if (conscrypt == null) chain else Array(chain.size) {
                reader.generateCertificate(chain[it].encoded.inputStream()) as X509Certificate
            }
            var refusal: CertificateException? = null
            for (set in sets) {
                try {
                    return set.value.checkServerTrusted(certificates, kind)
                } catch (e: CertificateException) {
                    refusal = refusal ?: e
                }
            }
            throw refusal ?: CertificateException("No authorities")
        }

        override fun checkClientTrusted(chain: Array<X509Certificate>, kind: String) = throw CertificateException("Not a server")
        override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
    }
}
