package de.duenndns.ssl

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.KeyStore
import java.security.cert.CertPathValidator
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.PKIXParameters
import java.security.cert.TrustAnchor
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.Collections
import javax.net.ssl.X509TrustManager

/** What an accepted certificate lets pass without a question. The certificates are self-made and protect nothing. */
class AcceptedAnchorTest {
    @get:Rule val folder = TemporaryFolder()

    private fun certificate(base64: String) = CertificateFactory.getInstance("X.509")
        .generateCertificate(Base64.getDecoder().decode(base64).inputStream()) as X509Certificate

    private val leaf = certificate(LEAF)
    private val child = certificate(CHILD_OF_LEAF)

    private fun store(vararg certificates: X509Certificate) = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
        load(null, null)
        certificates.forEachIndexed { i, it -> setCertificateEntry("c$i", it) }
    }

    /**
     * Validates as Android's TrustManagerImpl does: the platform PKIX validator with every accepted certificate as an
     * anchor, which nobody asks whether it is an authority. The JDK's own trust manager does ask, so it cannot stand in.
     */
    private class PlatformLike(private val accepted: KeyStore) : X509TrustManager {
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            if (accepted.getCertificateAlias(chain[0]) != null) return
            val path = chain.takeWhile { accepted.getCertificateAlias(it) == null }
            val anchors = Collections.list(accepted.aliases())
                .map { TrustAnchor(accepted.getCertificate(it) as X509Certificate, null) }.toSet()
            try {
                CertPathValidator.getInstance("PKIX").validate(
                    CertificateFactory.getInstance("X.509").generateCertPath(path),
                    PKIXParameters(anchors).apply { isRevocationEnabled = false },
                )
            } catch (e: java.security.GeneralSecurityException) {
                throw CertificateException(e)
            }
        }

        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = checkServerTrusted(chain, authType)
        override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
    }

    private val unknown = object : X509TrustManager {
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) =
            throw CertificateException("unknown")

        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = checkServerTrusted(chain, authType)
        override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
    }

    private fun manager(vararg accepted: X509Certificate, dir: File = folder.newFolder()): MemorizingTrustManager {
        val app = object : Application() {
            override fun getDir(name: String?, mode: Int) = dir
            override fun getMainLooper() = null
            override fun getSystemService(name: String) = null
        }
        return MemorizingTrustManager(app, unknown).also { manager ->
            accepted.forEach { manager.storeCert(it.subjectX500Principal.name, it) }
            val kept = store(*accepted)
            manager.appTrustManager = PlatformLike(kept)
        }
    }

    private fun passes(manager: MemorizingTrustManager, vararg chain: X509Certificate) = try {
        manager.nonInteractive.checkServerTrusted(arrayOf(*chain), "ECDHE_ECDSA")
        true
    } catch (e: CertificateException) {
        false
    }

    @Test fun thePlatformTakesACertificateSignedByAnAnchorWhichIsNoAuthority() {
        try {
            PlatformLike(store(leaf)).checkServerTrusted(arrayOf(child), "ECDHE_ECDSA")
            PlatformLike(store(leaf)).checkServerTrusted(arrayOf(child, leaf), "ECDHE_ECDSA")
        } catch (e: CertificateException) {
            fail("refused: ${e.cause}")
        }
    }

    @Test fun anAcceptedCertificateWhichIsNoAuthorityPassesForItselfOnly() {
        val manager = manager(leaf)
        assertNotNull(manager.getCertificate(leaf.subjectX500Principal.name))
        assertTrue(passes(manager, leaf))
        assertTrue(!passes(manager, child))
        assertTrue(!passes(manager, child, leaf))
    }

    @Test fun anAcceptedPrivateAuthorityStillVouches() {
        val authority = certificate(AUTHORITY)
        val intermediate = certificate(INTERMEDIATE)
        val issued = certificate(ISSUED)
        val manager = manager(authority)
        assertTrue(passes(manager, issued, intermediate))
        assertTrue(passes(manager, issued, intermediate, authority))
        assertTrue(passes(manager(intermediate), issued))
    }

    @Test fun anAuthorityAcceptedAsAServersOwnCertificateSignsForNoOther() {
        val authority = certificate(AUTHORITY)
        val intermediate = certificate(INTERMEDIATE)
        val issued = certificate(ISSUED)
        val dir = folder.newFolder()
        val manager = manager(authority, dir = dir)
        manager.storeServerCert(authority.subjectX500Principal.name, authority)
        manager.appTrustManager = PlatformLike(store(authority))
        assertTrue(passes(manager, authority))
        assertTrue(!passes(manager, issued, intermediate))
        assertTrue(!passes(manager, issued, intermediate, authority))
        // and after a restart
        val again = manager(dir = dir).also { it.appTrustManager = PlatformLike(store(authority)) }
        assertTrue(!passes(again, issued, intermediate))
    }

    @Test fun anAcceptedRootOfVersionOneStillVouches() {
        val root = certificate(OLD_ROOT)
        assertTrue(passes(manager(root), certificate(CHILD_OF_OLD_ROOT)))
        assertTrue(passes(manager(root), certificate(CHILD_OF_OLD_ROOT), root))
    }

    /** The keystore as an earlier version left it: the certificates, and no note about them. */
    private fun storedBefore(dir: File, vararg certificates: X509Certificate) =
        File(dir, "KeyStore.bks").outputStream().use { store(*certificates).store(it, "MTM".toCharArray()) }

    private fun reopened(dir: File, vararg anchors: X509Certificate) =
        manager(dir = dir).also { it.appTrustManager = PlatformLike(store(*anchors)) }

    private fun aliases(manager: MemorizingTrustManager) = Collections.list(manager.certificates)

    private fun fingerprint(certificate: X509Certificate) = java.security.MessageDigest.getInstance("SHA-256")
        .digest(certificate.encoded).joinToString("") { "%02x".format(it) }

    @Test fun theEarlierFileIsTakenOverOnceAndRemoved() {
        val authority = certificate(AUTHORITY)
        val dir = folder.newFolder()
        storedBefore(dir, authority)
        val earlier = File(dir, "KeyStore.bks.own").apply { writeText(fingerprint(authority) + "\n") }
        assertTrue(!passes(reopened(dir, authority), certificate(ISSUED), certificate(INTERMEDIATE)))
        assertTrue(!earlier.exists())
        // the keystore alone says it now
        assertTrue(!passes(reopened(dir, authority), certificate(ISSUED), certificate(INTERMEDIATE)))
    }

    @Test fun aServersOwnCertificateStaysRestrictedWhenTheEarlierFileIsMissingOrBroken() {
        val own = certificate(SAN_AUTHORITY)
        val signed = certificate(CHILD_OF_SAN_AUTHORITY)
        for (broken in listOf(null, "", "3f2a", "\u0000\u0000")) {
            val dir = folder.newFolder()
            storedBefore(dir, own)
            if (broken != null) File(dir, "KeyStore.bks.own").writeText(broken)
            val manager = reopened(dir, own)
            assertTrue("$broken", passes(manager, own))
            assertTrue("$broken", !passes(manager, signed))
        }
    }

    @Test fun anAuthorityWithoutAlternativeNamesStaysAsItWas() {
        val authority = certificate(AUTHORITY)
        val dir = folder.newFolder()
        storedBefore(dir, authority)
        assertTrue(passes(reopened(dir, authority), certificate(ISSUED), certificate(INTERMEDIATE)))
    }

    @Test fun theNoteIsNotListedAndGoesWithItsCertificate() {
        val own = certificate(SAN_AUTHORITY)
        val dir = folder.newFolder()
        val manager = manager(dir = dir)
        manager.storeServerCert("server", own)
        assertEquals(listOf("server"), aliases(manager))
        manager.deleteCertificate("server")
        val kept = KeyStore.getInstance(KeyStore.getDefaultType())
        File(dir, "KeyStore.bks").inputStream().use { kept.load(it, "MTM".toCharArray()) }
        assertEquals(0, kept.size())
    }

    @Test fun aReplacedCertificateLeavesNoNoteBehind() {
        val dir = folder.newFolder()
        val manager = manager(dir = dir)
        manager.storeServerCert("server", certificate(SAN_AUTHORITY))
        manager.storeServerCert("server", leaf)
        val kept = KeyStore.getInstance(KeyStore.getDefaultType())
        File(dir, "KeyStore.bks").inputStream().use { kept.load(it, "MTM".toCharArray()) }
        assertTrue(Collections.list(kept.aliases()).none { kept.getCertificate(it) == certificate(SAN_AUTHORITY) })
    }

    @Test fun twoAcceptsAtOnceAreBothNoted() {
        val certificates = listOf(certificate(AUTHORITY), certificate(SAN_AUTHORITY), certificate(OLD_ROOT), leaf)
        repeat(20) {
            val dir = folder.newFolder()
            val manager = manager(dir = dir)
            certificates.mapIndexed { i, it -> Thread { manager.storeServerCert("server$i", it) } }
                .onEach { it.start() }.forEach { it.join() }
            val kept = KeyStore.getInstance(KeyStore.getDefaultType())
            File(dir, "KeyStore.bks").inputStream().use { kept.load(it, "MTM".toCharArray()) }
            assertEquals(8, kept.size())
        }
    }

    private companion object {
        const val SAN_AUTHORITY =
            "MIIBmDCCAT6gAwIBAgIUXzUiIXWzsbym23Q/aDfqbDJtF6QwCgYIKoZIzj0EAwIwFjEUMBIGA1UEAwwLTG9uZyBTYW4gQ0EwIBcN" +
            "MjYxMjI3MDkzMDEwWhgPMjEyNjEyMDMwOTMwMTBaMBYxFDASBgNVBAMMC0xvbmcgU2FuIENBMFkwEwYHKoZIzj0CAQYIKoZIzj0D" +
            "AQcDQgAE2YMVxxX25NJQx4IMOm8EqUx2kCnjHAXRuucyPzHIAjV8diyyfeeCOfXAGeZbHxySaTHBKR9mDWMB+rfueijr9KNoMGYw" +
            "HQYDVR0OBBYEFHD86CPmjyiOUOCrfp7QW7Zuu9oQMB8GA1UdIwQYMBaAFHD86CPmjyiOUOCrfp7QW7Zuu9oQMA8GA1UdEwEB/wQF" +
            "MAMBAf8wEwYDVR0RBAwwCoIIc2FuLnRlc3QwCgYIKoZIzj0EAwIDSAAwRQIhAJ6EEDCLfyozzKsJwOgSVX5q7HfQj+TOnziOs6h9" +
            "atsiAiABaHg+9eD5Q+A44yNi9QuVyuBVnnLYgUQBKLGZDZArHQ=="
        const val CHILD_OF_SAN_AUTHORITY =
            "MIIBfDCCASKgAwIBAgIUXzKjmh5s1GlImClTt0nW4I/pCoowCgYIKoZIzj0EAwIwFjEUMBIGA1UEAwwLTG9uZyBTYW4gQ0EwIBcN" +
            "MjYxMjI3MDkzMDEwWhgPMjEyNjEyMDMwOTMwMTBaMBUxEzARBgNVBAMMCm90aGVyLnRlc3QwWTATBgcqhkjOPQIBBggqhkjOPQMB" +
            "BwNCAAT3gSakly9FM5Cc3L2ZaSCw44UJjJPrXC5GV6aNRWmQyzdIid5tfJO5ePWPhVqHJKrSZIwwd17kzART5Vof6SgCo00wSzAJ" +
            "BgNVHRMEAjAAMB0GA1UdDgQWBBS4WTJmSLOLTrBUvuf4LNeVNa5HITAfBgNVHSMEGDAWgBRw/Ogj5o8ojlDgq36e0Fu2brvaEDAK" +
            "BggqhkjOPQQDAgNIADBFAiAfS/XlOx9hWc8RYMkmtTovcLXzLyPDU5di+bmjr+O3VwIhAOHgAmqyeHGJ6c4lSb+x+dRFKA+Ely04" +
            "PViDwHQ8sy2v"
        const val LEAF =
            "MIIBXDCCAQGgAwIBAgIUGKBcHgZGb8q9TxjxxuNYsb96tjUwCgYIKoZIzj0EAwIwFDESMBAGA1UEAwwJbGVhZi50ZXN0MCAXDTI2" +
            "MTIyNjExMDQyNFoYDzIxMjYxMjAyMTEwNDI0WjAUMRIwEAYDVQQDDAlsZWFmLnRlc3QwWTATBgcqhkjOPQIBBggqhkjOPQMBBwNC" +
            "AASdS+d17pudRSt8e/7IHntu99HoNFBspFe4APvRuiK86zIsdNX+9UB2y7aMovW/7sprpxz6xbhsTjevjo4sdAtNoy8wLTAMBgNV" +
            "HRMBAf8EAjAAMB0GA1UdDgQWBBRXQj/5AV8eL58P9PQrVqRyKxH8lzAKBggqhkjOPQQDAgNJADBGAiEAnX2pOkMzGug8+uUps/3u" +
            "2FM7t/ZV4OMf249x87wGxbcCIQDePnL74CwMgYcJqKnbPsgqBroz6HRr6HUTmBdZKyiYmQ=="
        const val CHILD_OF_LEAF =
            "MIIBcDCCARWgAwIBAgIJAKh9miPtv8pSMAoGCCqGSM49BAMCMBQxEjAQBgNVBAMMCWxlYWYudGVzdDAgFw0yNjEyMjYxMTA0MjRa" +
            "GA8yMTI2MTIwMjExMDQyNFowFTETMBEGA1UEAwwKY2hpbGQudGVzdDBZMBMGByqGSM49AgEGCCqGSM49AwEHA0IABHWMFTYRcKP0" +
            "C1U973gt3Fj6/GcyQX+0I+8JTRtj+Sm/rDajQqpRzNAVruqxEry5XAqMOELdLelBBtBoN5O3CdOjTTBLMAkGA1UdEwQCMAAwHQYD" +
            "VR0OBBYEFHPUeJa/nY1bzxXmJUFNO6uBckrSMB8GA1UdIwQYMBaAFFdCP/kBXx4vnw/09CtWpHIrEfyXMAoGCCqGSM49BAMCA0kA" +
            "MEYCIQDLUsx5reodsUjjAhk2ojTliqVYqJMkbsCQfzKGG/opIQIhALPbxeqch9uOkIOUrZCecirMZ26cYOA5EfhQt5d2m/Vl"
        const val AUTHORITY =
            "MIIBWzCCAQCgAwIBAgIUJHI8Zn9EFzGKZfnaxgEljNjCne4wCgYIKoZIzj0EAwIwEjEQMA4GA1UEAwwHTG9uZyBDQTAgFw0yNjEy" +
            "MjYxMTA0MjRaGA8yMTI2MTIwMjExMDQyNFowEjEQMA4GA1UEAwwHTG9uZyBDQTBZMBMGByqGSM49AgEGCCqGSM49AwEHA0IABPQU" +
            "NDEH9malB5bvOjsKp8dEJbjNMidP7ERapWNFV6nxM3DSMDdnJolbNwNw/leuZ7nkU40WaQbOMyBa62nY082jMjAwMA8GA1UdEwEB" +
            "/wQFMAMBAf8wHQYDVR0OBBYEFMFOVmkiOQ4JE89V3I1XY3sLxPimMAoGCCqGSM49BAMCA0kAMEYCIQD/lPI1U02TLFHmsiYIsSoQ" +
            "q8eL8Jq3Wgml57PJ/3f4GQIhAI6Uk42xQgzzOyJBR4tT8hfs45huk0ctyP16giJEDiV2"
        const val INTERMEDIATE =
            "MIIBdzCCARygAwIBAgIIF520CKO1nFowCgYIKoZIzj0EAwIwEjEQMA4GA1UEAwwHTG9uZyBDQTAgFw0yNjEyMjYxMTA0MjRaGA8y" +
            "MTI2MTIwMjExMDQyNFowHDEaMBgGA1UEAwwRTG9uZyBJbnRlcm1lZGlhdGUwWTATBgcqhkjOPQIBBggqhkjOPQMBBwNCAAQxUKzs" +
            "8nlUht964bQG15/MI2ZCrZPgdTAXOdbfanpXD2Qr4H3cr9Q5UKvWJ3IADCYa272lvdd+9tEgurJZBzM+o1AwTjAMBgNVHRMEBTAD" +
            "AQH/MB0GA1UdDgQWBBRg6dmhFLcenOmujOdLQVDSFwPjoTAfBgNVHSMEGDAWgBTBTlZpIjkOCRPPVdyNV2N7C8T4pjAKBggqhkjO" +
            "PQQDAgNJADBGAiEA26Y9sxJUOjjmNlZSmtyMZGVpLAakEAG1p8d3AGiFKQ0CIQC7pswT+UZVwpSGbhkd6GWRDPVeBuVFdmQt7y0X" +
            "yS9SpQ=="
        const val ISSUED =
            "MIIBdzCCAR2gAwIBAgIIUgXDfieuhSEwCgYIKoZIzj0EAwIwHDEaMBgGA1UEAwwRTG9uZyBJbnRlcm1lZGlhdGUwIBcNMjYxMjI2" +
            "MTEwNDI0WhgPMjEyNjEyMDIxMTA0MjRaMBYxFDASBgNVBAMMC2lzc3VlZC50ZXN0MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE" +
            "uy+Jx3GVgTxtJn9wJUNZEQh6grueRMp85eSI3Fkr+CXSmvKnE56GdRKzUw2TnfWo91j6dZdX//LB5e/pkLp4G6NNMEswCQYDVR0T" +
            "BAIwADAdBgNVHQ4EFgQUDzwIBtmNs0D2xkbbVs19Pe07uoQwHwYDVR0jBBgwFoAUYOnZoRS3HpzproznS0FQ0hcD46EwCgYIKoZI" +
            "zj0EAwIDSAAwRQIhAPShhfMoRKvkCEeBuFq9Qu19WebzgASy575cM2H1U28fAiBpYXrD7ZcqjN2U5FcCKZhyJJU2AVuG7A1SLPcd" +
            "1xwObg=="
        const val OLD_ROOT =
            "MIIBLTCB0wIUT55fzF5WikLPZW+G8ELt9b67MwMwCgYIKoZIzj0EAwIwGDEWMBQGA1UEAwwNTG9uZyBPbGQgUm9vdDAgFw0yNjEy" +
            "MjYxMTA0MjRaGA8yMTI2MTIwMjExMDQyNFowGDEWMBQGA1UEAwwNTG9uZyBPbGQgUm9vdDBZMBMGByqGSM49AgEGCCqGSM49AwEH" +
            "A0IABKVrripWZbB0djD2eDCziRxK6f3rvnxalUcFuypH5de6N2MY7CqgInrdGMrPD5awRIpKheBjqx6GO968WBi9lCUwCgYIKoZI" +
            "zj0EAwIDSQAwRgIhAMyVfPaP97v83gRRDm7p+/1aRFzQXX0Db6ivKPvqY3uKAiEA6mOWLa0XbZHrOxkOCyIKdsNVf6WUgrXM5GgE" +
            "6jUWbv4="
        const val CHILD_OF_OLD_ROOT =
            "MIIBlTCCATqgAwIBAgIJAOzdsEoy1cn0MAoGCCqGSM49BAMCMBgxFjAUBgNVBAMMDUxvbmcgT2xkIFJvb3QwIBcNMjYxMjI2MTEw" +
            "NDI0WhgPMjEyNjEyMDIxMTA0MjRaMBgxFjAUBgNVBAMMDW9sZGNoaWxkLnRlc3QwWTATBgcqhkjOPQIBBggqhkjOPQMBBwNCAARn" +
            "Nw5g1MUfRuBtB3a3W6PBob0mmPxKTJ4eMADzn+CSAa9Nc/5CKqvbHtyxSU8x1QG9pG50ms8tOk6G3WZHrRdao2swaTAJBgNVHRME" +
            "AjAAMB0GA1UdDgQWBBT03zvJ/pndxorqCMhp9rEYURZEkDA9BgNVHSMENjA0oRykGjAYMRYwFAYDVQQDDA1Mb25nIE9sZCBSb290" +
            "ghRPnl/MXlaKQs9lb4bwQu31vrszAzAKBggqhkjOPQQDAgNJADBGAiEAh2JmJlrF87TNgZyu0ztfxZZdC2Fenk1Is5qQ5LO2veUC" +
            "IQDt/r9a47HlgE8fDQZNO9VkYzeHMFRaCF8NkHUkIEo69w=="
    }
}
