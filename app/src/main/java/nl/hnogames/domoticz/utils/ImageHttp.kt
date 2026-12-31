package nl.hnogames.domoticz.utils

import nl.hnogames.domoticzapi.Utils.LoginHeaders
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okio.ByteString
import java.security.cert.Certificate
import java.util.Locale
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * The HTTP client of camera and other images. It decides on a certificate as the API calls do, without ever asking the
 * user, and sends the login to the configured server alone.
 */
object ImageHttp {
    /** The server in use and how to sign in there. It holds passwords: no toString of its own. */
    class Login(
        val serverUrl: String?,
        val cookie: String?,
        val username: String?,
        val password: String?,
        val basic: Boolean,
        /** The password cannot be read: no Basic is sent. */
        val unreadable: Boolean = false,
    )

    /**
     * [trust] refuses what neither the system nor the user accepted. [accepted] is the certificate the user accepted for
     * a host name it was not made for. [login] is asked at each request, redirects included.
     */
    fun client(
        trust: X509TrustManager,
        accepted: (String) -> Certificate?,
        login: () -> Login?,
    ): OkHttpClient.Builder {
        val ssl = SSLContext.getInstance("TLS")
        ssl.init(null, arrayOf(trust), null)
        val usual = OkHttpClient().hostnameVerifier()
        val names = HostnameVerifier { host, session ->
            usual.verify(host, session) || try {
                session.peerCertificates[0] == accepted(host.lowercase(Locale.US))
            } catch (e: Exception) {
                false
            }
        }
        return OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_1_1))
            .sslSocketFactory(ssl.socketFactory, trust)
            .hostnameVerifier(names)
            .addNetworkInterceptor(signIn(login))
    }

    /** A network interceptor, so it sees every hop of a redirect. */
    private fun signIn(login: () -> Login?) = Interceptor { chain ->
        val request = chain.request()
        val builder = request.newBuilder().removeHeader("Authorization").removeHeader("Cookie")
        val now = login()
        if (now != null && isServer(now.serverUrl, request.url())) {
            val login = LoginHeaders.password(now.username, now.password)
            if (now.unreadable) login.withoutBasic()
            val headers = login
                .addTo(null, now.cookie, now.basic) { ByteString.of(*it).base64() }
            headers.forEach { (name, value) -> builder.header(name, value) }
        }
        // images need no cookie, and the debug log of requests prints the headers of an answer
        chain.proceed(builder.build()).newBuilder().removeHeader("Set-Cookie").build()
    }

    /** Same scheme, host and port as the configured server. */
    fun isServer(serverUrl: String?, url: HttpUrl): Boolean {
        val server = serverUrl?.let { HttpUrl.parse(it) } ?: return false
        return server.scheme() == url.scheme() && server.host() == url.host() && server.port() == url.port()
    }
}
