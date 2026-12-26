package nl.hnogames.domoticz.utils

import de.duenndns.ssl.AcceptedCertificates
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64

/** Self-made certificates: an authority valid for long, and the others expired since 2017. */
class AcceptedCertificatesTest {
    private fun certificate(base64: String) = CertificateFactory.getInstance("X.509")
        .generateCertificate(Base64.getDecoder().decode(base64).inputStream()) as X509Certificate

    private val authority = certificate(AUTHORITY)
    private val own = certificate(SELF_SIGNED)
    private val stranger = certificate(STRANGER)
    private val issued = certificate(ISSUED)
    private val forged = certificate(FORGED)

    private fun accepted(vararg certificates: X509Certificate) = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
        load(null, null)
        certificates.forEachIndexed { i, it -> setCertificateEntry("c$i", it) }
    }

    private fun trusts(accepted: KeyStore, expired: Boolean, vararg chain: X509Certificate) =
        AcceptedCertificates.trustsDespite(arrayOf(*chain), accepted, expired)

    @Test fun anAcceptedCertificateStaysAcceptedWhenItExpires() {
        assertTrue(trusts(accepted(own), true, own))
    }

    @Test fun anExpiredCertificateNobodyAcceptedIsNotTrusted() {
        assertFalse(trusts(accepted(), true, stranger))
        assertFalse(trusts(accepted(own, authority), true, stranger))
        // an accepted certificate which the server merely sends along vouches for nothing
        assertFalse(trusts(accepted(own), true, stranger, own))
    }

    @Test fun anExpiredCertificateOfAnAcceptedAuthorityIsTrusted() {
        assertTrue(trusts(accepted(authority), true, issued))
        assertTrue(trusts(accepted(authority), true, issued, authority))
        assertFalse(trusts(accepted(authority), false, issued))
        assertFalse(trusts(accepted(own), true, issued, authority))
    }

    @Test fun theNameOfAnAcceptedAuthorityWithoutItsKeyIsNotEnough() {
        assertFalse(trusts(accepted(authority), true, forged))
        assertFalse(trusts(accepted(authority), true, forged, authority))
    }

    private companion object {
        const val AUTHORITY =
            "MIIBTjCB9aADAgECAgkAz0um1TF4UCkwCgYIKoZIzj0EAwMwEjEQMA4GA1UEAxMHVGVzdCBDQTAgFw0wNjEyMjYwOTEzNTlaGA8y" +
            "MTA2MTIwMjA5MTM1OVowEjEQMA4GA1UEAxMHVGVzdCBDQTBZMBMGByqGSM49AgEGCCqGSM49AwEHA0IABO/FPDvh131tov6jsXyT" +
            "+fwlBoLSAqpJb5MgiP+G4QdApmoGWZ/iolHjqe0azIosR9pIMCSEuWDWuoV5zlxn6GWjMjAwMB0GA1UdDgQWBBRgL2ET5h8acfYX" +
            "9Hmrj+X5TClzcjAPBgNVHRMBAf8EBTADAQH/MAoGCCqGSM49BAMDA0gAMEUCIGOzJjZIOHqj9lgNMRXLMCDVxdkxUjM13VJlzeTf" +
            "EYuEAiEA4FcKYpDjgKHlxb7k1AHm4xateH52M4uRocJ8wlOFS+c="
        const val SELF_SIGNED =
            "MIIBSjCB8KADAgECAgkAoAdYIeY0A0UwCgYIKoZIzj0EAwMwGTEXMBUGA1UEAxMOYWNjZXB0ZWQubG9jYWwwHhcNMTYxMjI2MDkx" +
            "NDAxWhcNMTcwMTI1MDkxNDAxWjAZMRcwFQYDVQQDEw5hY2NlcHRlZC5sb2NhbDBZMBMGByqGSM49AgEGCCqGSM49AwEHA0IABAau" +
            "qZNIdVzLoagUbqrbrQ9VrcABlO5VqHk8voqwYP39lfDErBtDwdWTtJ6Sg1iPQ3KaWvYkkLz3LziRTnn2QAWjITAfMB0GA1UdDgQW" +
            "BBSuju0ugAyGe76NsDzqXVCKRPoN9zAKBggqhkjOPQQDAwNJADBGAiEAnFAMXVj+1vz6wjCFCKxi2SwwoTFTSaJ9Tyx0yKdccJUC" +
            "IQCLrl5/RH+9IiP4cl4iJ2hVCOSGtRUf8dwqAoENfVzhJA=="
        const val STRANGER =
            "MIIBSTCB76ADAgECAghUdHL5Y+INGTAKBggqhkjOPQQDAzAZMRcwFQYDVQQDEw5zdHJhbmdlci5sb2NhbDAeFw0xNjEyMjYwOTE0" +
            "MDFaFw0xNzAxMjUwOTE0MDFaMBkxFzAVBgNVBAMTDnN0cmFuZ2VyLmxvY2FsMFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEYob9" +
            "vQmppnnq4vgZkMKAS/u/52gdhvRrIM0qi/X5T/ZJD+j5QNUi5gKz3E5a3YiKaccw0bMa6alUHjbPyq1H1qMhMB8wHQYDVR0OBBYE" +
            "FOD7omuKXrt7FzAEbAi8TjgCAChYMAoGCCqGSM49BAMDA0kAMEYCIQDEdkajpRlS5eZhUS82+TzxlD77REp74m8nzgpFGK2OTwIh" +
            "AOGOchww2ESKdbtp8GIPAF3OE3Twchvq1nEGsG4gj5L8"
        const val ISSUED =
            "MIIBYTCCAQagAwIBAgIJALfZ4HCQLIo0MAoGCCqGSM49BAMDMBIxEDAOBgNVBAMTB1Rlc3QgQ0EwHhcNMTYxMjI2MDkxNDAzWhcN" +
            "MTcwMTI1MDkxNDAzWjAVMRMwEQYDVQQDEwpsZWFmLmxvY2FsMFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEaJHxuKlxlOQP7jLH" +
            "S6JREQg/nwRtol80nDwzx40XbXYwiQ94IB6EEGQ0UmYlTal5pW3rkskO/SIE6u3BfHdZXaNCMEAwHQYDVR0OBBYEFKWb41MiwBXw" +
            "zxzd3uSHzcpKEGbKMB8GA1UdIwQYMBaAFGAvYRPmHxpx9hf0eauP5flMKXNyMAoGCCqGSM49BAMDA0kAMEYCIQC/VI0JQC2Z+7zG" +
            "jcIaNndL5YIh9qCzTwImtQz22k2ekAIhAIxKa+ttn0eRIzdsOuYBWTyag6FlI/zzcx408LuNyJj6"
        const val FORGED =
            "MIIBYDCCAQagAwIBAgIJAKx7ID8qXw0CMAoGCCqGSM49BAMDMBIxEDAOBgNVBAMTB1Rlc3QgQ0EwHhcNMTYxMjI2MDkxNDA1WhcN" +
            "MTcwMTI1MDkxNDA1WjAVMRMwEQYDVQQDEwpsZWFmLmxvY2FsMFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEUumzFOlAZ3zVYk74" +
            "aL17jU6nmKTfbf/ysRO4ydjRF/QT9XthangDF6OYU8W6fwb70PSVFYjstK9t41W2Q3wu8KNCMEAwHQYDVR0OBBYEFIiVgnYWwWpo" +
            "QWOCj50sywZzDlChMB8GA1UdIwQYMBaAFH0VsUYxTXO5SBiqyauejHWsGRabMAoGCCqGSM49BAMDA0gAMEUCIATO8fFCZQL9YqEK" +
            "/7JJWGgPGm35kodBj5LGGHI7oXkLAiEA239mF2YzxdHS6DsrEIC4SqPAgw/VC/kae7aqRkF3LpI="
    }
}
