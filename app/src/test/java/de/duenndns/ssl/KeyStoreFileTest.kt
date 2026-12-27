package de.duenndns.ssl

import android.app.Application
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64
import javax.net.ssl.X509TrustManager

/** What was accepted is not lost over a keystore which cannot be read or written. */
class KeyStoreFileTest {
    @get:Rule val folder = TemporaryFolder()

    // self-made and protects nothing
    private val certificate = CertificateFactory.getInstance("X.509")
        .generateCertificate(Base64.getDecoder().decode(CERTIFICATE).inputStream()) as X509Certificate

    private val unknown = object : X509TrustManager {
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) =
            throw CertificateException("unknown")

        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = checkServerTrusted(chain, authType)
        override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
    }

    private val dir by lazy { folder.newFolder() }
    private val file by lazy { File(dir, "KeyStore.bks") }
    private val earlier by lazy { File(dir, "KeyStore.bks.own") }
    private val garbage = "half of a keystore".toByteArray()

    private fun manager(): MemorizingTrustManager {
        val app = object : Application() {
            override fun getDir(name: String?, mode: Int) = dir
            override fun getMainLooper() = null
            override fun getSystemService(name: String) = null
        }
        return MemorizingTrustManager(app, unknown)
    }

    private fun aliases() = manager().certificates.toList()

    @Test fun anUnreadableKeystoreIsMovedAsideBeforeASaveReplacesIt() {
        file.writeBytes(garbage)
        earlier.writeText("fingerprint\n")
        val manager = manager()
        assertTrue(earlier.exists())
        assertArrayEquals(garbage, file.readBytes())
        manager.storeCert("a", certificate)
        assertArrayEquals(garbage, File(dir, "KeyStore.bks.unreadable").readBytes())
        // its notes go with it
        assertFalse(earlier.exists())
        assertEquals("fingerprint\n", File(dir, "KeyStore.bks.unreadable.own").readText())
        assertEquals(listOf("a"), aliases())

        // a second one does not replace the first
        file.writeBytes(garbage + 1)
        manager().storeCert("b", certificate)
        assertArrayEquals(garbage, File(dir, "KeyStore.bks.unreadable").readBytes())
        assertArrayEquals(garbage + 1, File(dir, "KeyStore.bks.unreadable.1").readBytes())
    }

    @Test fun aWriteWhichFailsLeavesTheFileAsItWas() {
        manager().storeCert("a", certificate)
        val before = file.readBytes()
        // nothing can be written where a directory is
        val next = File(dir, "KeyStore.bks.tmp")
        assertTrue(next.mkdir())
        File(next, "full").writeText("x")
        manager().storeCert("b", certificate)
        assertArrayEquals(before, file.readBytes())

        file.writeBytes(garbage)
        manager().storeCert("b", certificate)
        assertArrayEquals(garbage, file.readBytes())
        assertFalse(File(dir, "KeyStore.bks.unreadable").exists())
    }

    @Test fun whatAHalfDoneWriteLeftIsNotRead() {
        manager().storeCert("a", certificate)
        File(dir, "KeyStore.bks.tmp").writeBytes(garbage)
        assertEquals(listOf("a"), aliases())
        manager().storeCert("b", certificate)
        assertEquals(setOf("a", "b"), aliases().toSet())
        assertFalse(File(dir, "KeyStore.bks.tmp").exists())
    }

    @Test fun theEarlierFileStaysWhileThereIsNoKeystore() {
        earlier.writeText("fingerprint\n")
        manager()
        assertTrue(earlier.exists())
    }

    private companion object {
        const val CERTIFICATE = "MIIBXDCCAQGgAwIBAgIUGKBcHgZGb8q9TxjxxuNYsb96tjUwCgYIKoZIzj0EAwIwFDESMBAGA1UEAwwJbGVhZi50ZXN0MCAXDTI2" +
            "MTIyNjExMDQyNFoYDzIxMjYxMjAyMTEwNDI0WjAUMRIwEAYDVQQDDAlsZWFmLnRlc3QwWTATBgcqhkjOPQIBBggqhkjOPQMBBwNC" +
            "AASdS+d17pudRSt8e/7IHntu99HoNFBspFe4APvRuiK86zIsdNX+9UB2y7aMovW/7sprpxz6xbhsTjevjo4sdAtNoy8wLTAMBgNV" +
            "HRMBAf8EAjAAMB0GA1UdDgQWBBRXQj/5AV8eL58P9PQrVqRyKxH8lzAKBggqhkjOPQQDAgNJADBGAiEAnX2pOkMzGug8+uUps/3u" +
            "2FM7t/ZV4OMf249x87wGxbcCIQDePnL74CwMgYcJqKnbPsgqBroz6HRr6HUTmBdZKyiYmQ=="
    }
}
