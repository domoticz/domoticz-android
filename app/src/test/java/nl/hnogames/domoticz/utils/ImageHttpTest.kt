package nl.hnogames.domoticz.utils

import com.sun.net.httpserver.HttpServer
import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import okhttp3.HttpUrl
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.KeyStore
import java.security.cert.Certificate
import java.util.Base64
import java.util.Collections
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** Against servers on localhost; the certificate is a self-made one for the name "localhost" alone. */
class ImageHttpTest {
    private class Seen(val cookie: String?, val authorization: String?)

    private val servers = ArrayList<HttpServer>()
    private val seen: MutableList<Seen> = Collections.synchronizedList(ArrayList())
    private val password = "testpass".toCharArray()
    private val store = KeyStore.getInstance("PKCS12")
        .apply { load(ByteArrayInputStream(Base64.getDecoder().decode(PKCS12)), password) }
    private val certificate: Certificate = store.getCertificate("test")

    @After fun stop() = servers.forEach { it.stop(0) }

    private fun serve(https: Boolean, redirect: String? = null): String {
        val address = InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0)
        val server = if (https) HttpsServer.create(address, 0).apply {
            val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, password) }
            val ssl = SSLContext.getInstance("TLS").apply { init(keys.keyManagers, null, null) }
            httpsConfigurator = HttpsConfigurator(ssl)
        } else HttpServer.create(address, 0)
        server.createContext("/") { exchange ->
            seen.add(Seen(exchange.requestHeaders.getFirst("Cookie"), exchange.requestHeaders.getFirst("Authorization")))
            exchange.responseHeaders.add("Set-Cookie", "SID=2")
            if (redirect != null) {
                exchange.responseHeaders.add("Location", redirect)
                exchange.sendResponseHeaders(302, -1)
            } else {
                exchange.sendResponseHeaders(200, 2)
                exchange.responseBody.write("ok".toByteArray())
            }
            exchange.close()
        }
        server.start()
        servers.add(server)
        return (if (https) "https" else "http") + "://localhost:" + server.address.port + "/"
    }

    /** The system's trust, or with [accepted] that of a store which holds the test certificate. */
    private fun trust(accepted: Boolean): X509TrustManager {
        val known = if (!accepted) null else KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setCertificateEntry("test", certificate)
        }
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(known) }
        return factory.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    private fun get(url: String, server: String, accepted: Boolean = true, name: (String) -> Certificate? = { null }): String {
        val client = ImageHttp.client(trust(accepted), name) { ImageHttp.Login(server, "SID=1", "user", "secret", true) }
            .build()
        return client.newCall(Request.Builder().url(url).build()).execute().use { it.body()!!.string() }
    }

    /** What logs the requests sits above the client's network interceptor, and prints the headers of an answer. */
    @Test fun noCookieOfAnAnswerReachesTheRequestLog() {
        val url = serve(https = false)
        val client = ImageHttp.client(trust(true), { null }) { null }.build()
        client.newCall(Request.Builder().url(url).build()).execute().use { assertNull(it.header("Set-Cookie")) }
    }

    private fun assertSignedIn(request: Seen) {
        assertEquals("SID=1", request.cookie)
        assertEquals("Basic " + Base64.getEncoder().encodeToString("user:secret".toByteArray()), request.authorization)
    }

    private fun assertNoLogin(request: Seen) {
        assertNull(request.cookie)
        assertNull(request.authorization)
    }

    @Test fun anUnknownCertificateIsRefusedAndNoLoginIsSent() {
        val url = serve(https = true)
        assertThrows(SSLException::class.java) { get(url, url, accepted = false) }
        assertTrue(seen.isEmpty())
    }

    @Test fun anAcceptedCertificateLoads() {
        val url = serve(https = true)
        assertEquals("ok", get(url, url))
        assertSignedIn(seen.single())
    }

    @Test fun anotherNameNeedsTheCertificateAcceptedForIt() {
        val url = serve(https = true).replace("localhost", "127.0.0.1")
        assertThrows(SSLException::class.java) { get(url, url) }
        assertTrue(seen.isEmpty())
        assertEquals("ok", get(url, url, name = { if (it == "127.0.0.1") certificate else null }))
    }

    @Test fun aRedirectToAnotherPortGetsNoLogin() {
        val other = serve(https = false)
        val url = serve(https = false, redirect = other)
        assertEquals("ok", get(url, url))
        assertSignedIn(seen[0])
        assertNoLogin(seen[1])
    }

    @Test fun aRedirectFromHttpsToHttpGetsNoLogin() {
        val plain = serve(https = false)
        val url = serve(https = true, redirect = plain)
        assertEquals("ok", get(url, url))
        assertSignedIn(seen[0])
        assertNoLogin(seen[1])
    }

    @Test fun anImageElsewhereGetsNoLogin() {
        val other = serve(https = false)
        assertEquals("ok", get(other, serve(https = false)))
        assertNoLogin(seen.single())
    }

    @Test fun plainHttpWorks() {
        val url = serve(https = false)
        assertEquals("ok", get(url, url))
        assertSignedIn(seen.single())
    }

    @Test fun anUnreadableLoginSendsTheCookieButNoBasic() {
        val url = serve(https = false)
        val client = ImageHttp.client(trust(true), { null }) {
            ImageHttp.Login(url, "SID=1", "user", "", basic = true, unreadable = true)
        }.build()
        client.newCall(Request.Builder().url(url).build()).execute().close()
        assertEquals("SID=1", seen.single().cookie)
        assertNull(seen.single().authorization)
    }

    private fun parsed(url: String) = HttpUrl.parse(url)!!

    @Test fun theServerIsSchemeHostAndPort() {
        val server = "https://home.example/camsnapshot.jpg?idx=0"
        assertTrue(ImageHttp.isServer(server, parsed("https://HOME.example:443/other")))
        for (url in listOf("http://home.example:443/", "https://home.example:8443/", "https://sub.home.example/"))
            assertFalse(url, ImageHttp.isServer(server, parsed(url)))
        assertFalse(ImageHttp.isServer(null, parsed(server)))
    }

    private companion object {
        /** A key and certificate made for this test with keytool; they protect nothing. */
        const val PKCS12 =
            "MIIKEAIBAzCCCboGCSqGSIb3DQEHAaCCCasEggmnMIIJozCCBaoGCSqGSIb3DQEHAaCCBZsEggWXMIIFkzCCBY8GCyqGSIb3DQEM" +
            "CgECoIIFQDCCBTwwZgYJKoZIhvcNAQUNMFkwOAYJKoZIhvcNAQUMMCsEFICSXRGzB5ghB7LeEIkETIKzWTHxAgInEAIBIDAMBggq" +
            "hkiG9w0CCQUAMB0GCWCGSAFlAwQBKgQQ7yFZFG8P7VSoeAMRupanbQSCBNDWr3GCsAGANclRO8kfC+kF7IamZo7Z/EBRz7VFlVEk" +
            "DoeeVDSTlhH5CJlzhGcghrIj3vxki61oiHtk7RWlL1s38A8oxUttQrSs2GkrSwoGB80mSAxjJ+Bb4FH6370wL0n5/JxAxNcesV/L" +
            "VxJgJsy0+nl3JIoolJyle42QWgmNMPaoMZ2+TBx7+P9JyjKnAdqXZnR2JRhw2R/ac64mwzON/m/3KUehrVM2cp9GZxwny50+LFu0" +
            "vseawH/r5C1EvqsrTcbfbe4WwMRwTCWE9q24R1SEbW2DBkoKot58YjbAUOwiShghKES5Z40dAipt7fo1dBZWMz45gKS20XqmB4Hk" +
            "TQTMKduK0+EMIud67+nvXoyZFdym5vWHTIZNsIWhyc2Fw2fvtyqnyeXJatIKz5wvEYUGLGEI0AB4hstw3o8jO4lncdmhF05UMDpt" +
            "N8DZue5ZR6PaFs6f9qgWzu58576WMYaCRMx1dBIj56y7nxEBPQigG2bhu/qs6M9EjEJI9Zo97DPkGNJRGZCVHfxniZRS+qnEaIrQ" +
            "MTkjPQrWGM70Hmdn1kTt3atBAV0IO3c9V5Ok8/osUJHFxI9xfwYKz4A64m8K+q+L4txa3TzSGrT/juNZZy1+OxKYl2ena6gD8y7r" +
            "x61MdU/LL4FDJiKB+yHXxwRKJyKnGtQR1MZWv056nxMBKDfLLAlo936Q+Woy7RzZmf131D+tzOiyVPLzGtn97seBJsvxyNA18KrV" +
            "51J/fux160cxnEig/U8cKRu/APwacK/wvPnE9dDt3R6dIuhTXn3FlTkWzpCkgEFV5fLapVkILtuDNDLuET/8x71oqiyf4wZF22Xo" +
            "SLEA6qls0ESzGGPhhjZrPkcKXzGf2vOiRddS/DYVHhOPWFnCuUUfZ6Li5G9mz3NjBiIpb42rjehhtmkzXIvkOa0UFH+nTKrOZHcn" +
            "kVWrpV7/z0YEjsAVLcaizcZPnskiw9qzbSiz8xRzjEvgq9bXjRf9WyPkrU78Fe9YihbGFvUU7KUyavOoGGx7RbnZHCgLgRqFnoGi" +
            "S59CTWCsd4qCLrpWNGG6XurrE1Mu6oVb/OqV1UsICE6v0j9u83bCcjkYANbmRMx1DuzwvnTtvKSVEd4lGxJimJ1KJGmE8AWPURf+" +
            "0GpOjKxUbqwjp26cv6I4loyow20fKdIMK/xwi88Pca25xqyd7A7QovvOmyoR6Ta5o3kWJPChzHAql/4XkniU89oFCzivAJPAynYr" +
            "arQIloKUza3nM6dLgo3WpwqVe83yLXVo17Etwcw9WXQ3/5s1RVlgocAZwWAsJHITxiyCSW/XxAyFtKh3Ee03+44XC8fx89RgP79a" +
            "YV2gg/rfB0K3pz4bD2ql0PEeDlFbxIsZdBvwq+wQFwuvtVLam1DPj3FeUMzv3H8pJNZFctKW1nb+yEeJgrFySMHAhbUiIkzrAarZ" +
            "trzGQpO2ZG/eDShaMptnacuTGlsLHh4ZKk/Y1QOv7+HFqeNQXX00eCqqV/DVnEnW0JCjNmUv+PjW5l5o8yc50nIUQIytebGaQXSg" +
            "kUE+R4jZI0ZUzln5j8Z84CIvKrhPVJIT4S5TAKn9GReLKw9PD0XKa4UXlLSGJ7nrHeuCABawPRCg43gu6kpvy7TNMVD/DlaJjaPl" +
            "mTE8MBcGCSqGSIb3DQEJFDEKHggAdABlAHMAdDAhBgkqhkiG9w0BCRUxFAQSVGltZSAxNzk4MTk5MjI2ODE3MIID8QYJKoZIhvcN" +
            "AQcGoIID4jCCA94CAQAwggPXBgkqhkiG9w0BBwEwZgYJKoZIhvcNAQUNMFkwOAYJKoZIhvcNAQUMMCsEFLRCNeWsJoThrj64baG+" +
            "4Gwp+R0nAgInEAIBIDAMBggqhkiG9w0CCQUAMB0GCWCGSAFlAwQBKgQQLINyupKslY7eMebZAGyC7ICCA2C/zSFtg1QXIa7NsS25" +
            "QfF2XpgErHO3uQCwyoD5FI7DMexHR+BVBNVNKPOvb3I0UeYq/rdy6KWt8TsyI+tL7sSpAriF+KTp8esatVLXQcucl02T3Uv6gpfO" +
            "kXnb2fcKp7yFwJytPpct09v6s4LDy832nT9vUX+AwQSsycr4dTAnuw6Ym0fEhgrnpRKp4NLMQ/KJQmNi4FSbl+hSdlhT9Bz+Ix4r" +
            "YAo+pmRn8rmDpfkZ6RkhLJ0Rw3n+AC/2kg+q5CCRbKY/FpJlntk2C2709IotyirTWCDNceMJkSdHDWAKnypUGj/bCn0w55JcddcY" +
            "swtmQjzG6M+df4rjEmc41Lj5NykMmw3dhb0MaMQ2KX07Kt6/ymSEE12pfcFceNN/6uYFOmRasz4M7jbw9rnrGcagSydGxKIjnVzl" +
            "bVuACyGcFa51wE+xC+AicM6aH78iDRl0UOfhnE7cwACcZ0/7rUjnmU4BE8ZEgyRioxrtlF8PZBC6KJBUn0jwW2uyTDqCm6UsuHB4" +
            "D2LuQEhtJSabKNmxTHltHDOWbfSsuvtGuFBTyRknt6aok0foVOPWOhzqws7GxYt17aS5s1/xD/0TO2XAjMpBtk/sk6oA/SqWvsAf" +
            "xNERbdmg1alEzZDHWG8CHxJsjiDDkPGC1cid+u9uGgV/7HL/0q0mCesqmYka8PAhhNIq6vWWnDBKKcZH2U5Acf2rnpvoJk4ENfAG" +
            "TKuxQiSfWNQihV/C9Wr4o0dZHVQQAoywuXIC6wW3jR3rt1B1BjXJ0C+N/ogPnnstjkcFw17WaXMKpswP8GG61/qf0yspBFgEUkYo" +
            "r9P6+Zhh8qcyL6Sz0Qq6P7JLZhvI5Onkj38bWpdJsyyAai3yxwICamG6Wa8r+yqUYnjX9kp3LSISRfL6FaCfyXPxVTbeAKYdx3iI" +
            "6vK/7R2WLEGDQhrXGFiiyTTN3qAjNUO1OaQH8B8hm6mQRt/2S7ooPzVT5G6Sc5dKSgLZVnxGyMQqip+QuMDozvYAxkX4kpZ11r/R" +
            "fnFYHQy4GKqQM71ZQuFwQtxNQ6CD+Y/U4+0GDAhAWbvDIB6uGYZrbA8r3WprI5JlOJWYTaIjNT7erGnEUeG1exN9GJiL+g/D+2Sm" +
            "4e3cw6Fi0cuLj0njxEOajD+RZkW6A/BSp0swTTAxMA0GCWCGSAFlAwQCAQUABCCAAnO9EE/MnMwSxYJPYmk4SIh7o5fLs1ku1Ywh" +
            "gHmNdgQUVW3g/kXisvJvjRpxGI2T0pKRXMECAicQ"
    }
}
