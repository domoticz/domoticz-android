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

    @Test fun anExpiredCertificateSignedByAServersOwnCertificateIsNotTrusted() {
        val store = accepted(authority)
        val print = java.security.MessageDigest.getInstance("SHA-256").digest(authority.encoded)
            .joinToString("") { "%02x".format(it) }
        store.setCertificateEntry("own:$print", authority)
        assertFalse(trusts(store, true, issued))
        assertFalse(trusts(store, true, issued, authority))
        assertTrue(trusts(store, true, authority))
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

    @Test fun anAcceptedCertificateWhichIsNoAuthorityVouchesForNoOther() {
        val leaf = certificate(LEAF)
        val child = certificate(CHILD_OF_LEAF)
        assertTrue(trusts(accepted(leaf), true, leaf))
        assertFalse(trusts(accepted(leaf), true, child))
        assertFalse(trusts(accepted(leaf), true, child, leaf))
    }

    @Test fun anAcceptedRootOfVersionOneStillVouches() {
        val root = certificate(OLD_ROOT)
        assertTrue(trusts(accepted(root), true, certificate(CHILD_OF_OLD_ROOT)))
    }

    @Test fun aRenewalOfAnAcceptedSelfSignedCertificateWithItsKeyAndNamePasses() {
        val kept = accepted(certificate(RENEW_FIRST))
        assertTrue(AcceptedCertificates.vouchesFor(arrayOf(certificate(RENEWED)), kept))
        assertTrue(AcceptedCertificates.vouchesFor(arrayOf(certificate(PLAIN_RENEWED)), accepted(certificate(PLAIN_FIRST))))
    }

    @Test fun anotherKeyNameSignerOrDateIsNoRenewal() {
        val kept = accepted(certificate(RENEW_FIRST))
        for (other in listOf(OTHER_KEY, OTHER_NAME, OTHER_SIGNER, RENEWED_EXPIRED)) {
            assertFalse(AcceptedCertificates.vouchesFor(arrayOf(certificate(other)), kept))
            assertFalse(AcceptedCertificates.trustsDespite(arrayOf(certificate(other)), kept, true))
        }
    }

    /** All of one key and subject, and able to sign others, as openssl makes them by default. */
    @Test fun aRenewalHasTheSameAlternativeNames() {
        val first = certificate(SAN_FIRST)
        fun passes(kept: X509Certificate, presented: String, expired: Boolean) =
            trusts(accepted(kept), expired, certificate(presented)) ||
                AcceptedCertificates.vouchesFor(arrayOf(certificate(presented)), accepted(kept))
        assertTrue(passes(first, SAN_FIRST, false))
        // the order says nothing
        assertTrue(AcceptedCertificates.vouchesFor(arrayOf(certificate(SAN_REORDERED)), accepted(first)))
        for (other in listOf(SAN_WIDER, SAN_OTHER, SAN_NONE)) {
            assertFalse(passes(first, other, false))
            assertFalse(passes(first, other, true))
        }
        assertFalse(passes(certificate(SAN_NONE), SAN_OTHER, false))
    }

    @Test fun onlyASelfSignedCertificateIsRenewed() {
        assertFalse(AcceptedCertificates.vouchesFor(arrayOf(certificate(SAN_FIRST)), accepted(certificate(SIGNED))))
    }

    private companion object {
        const val SAN_FIRST =
            "MIIBnjCCAUSgAwIBAgIUGZ0xIAYVeqH8szvvWKuQ31KG2EAwCgYIKoZIzj0EAwIwFTETMBEGA1UEAwwKcmVuZXcudGVzdDAgFw0y" +
            "NjEyMjYxMzMxMDBaGA8yMTI2MTIwMjEzMzEwMFowFTETMBEGA1UEAwwKcmVuZXcudGVzdDBZMBMGByqGSM49AgEGCCqGSM49AwEH" +
            "A0IABDIrEaSlSHt+zg0R1dK70U9N2HBlAojpm/r3EuMrjWChB6EGGDgbNlYPMngsXjFLVP8bW8Q2KmJa4lsnRWOHO1CjcDBuMB0G" +
            "A1UdDgQWBBSTuYbNYEgO5ARCCX+5R4S6deXgIDAfBgNVHSMEGDAWgBSTuYbNYEgO5ARCCX+5R4S6deXgIDAPBgNVHRMBAf8EBTAD" +
            "AQH/MBsGA1UdEQQUMBKCCnJlbmV3LnRlc3SHBMAAAgEwCgYIKoZIzj0EAwIDSAAwRQIgSBGo8Oytux4AhKTztIUzR/Jf47ODpaqf" +
            "TaJd2EcYqYgCIQCHnxKhZJ23CPib7DuA8KKvoRoo6qhDiPrV7utbU+DFLw=="
        const val SAN_REORDERED =
            "MIIBnzCCAUSgAwIBAgIUUXZrzY5saqJLKpTUNDaYFD+G/DUwCgYIKoZIzj0EAwIwFTETMBEGA1UEAwwKcmVuZXcudGVzdDAgFw0y" +
            "NjEyMjYxMzMxMDBaGA8yMTI2MTIwMjEzMzEwMFowFTETMBEGA1UEAwwKcmVuZXcudGVzdDBZMBMGByqGSM49AgEGCCqGSM49AwEH" +
            "A0IABDIrEaSlSHt+zg0R1dK70U9N2HBlAojpm/r3EuMrjWChB6EGGDgbNlYPMngsXjFLVP8bW8Q2KmJa4lsnRWOHO1CjcDBuMB0G" +
            "A1UdDgQWBBSTuYbNYEgO5ARCCX+5R4S6deXgIDAfBgNVHSMEGDAWgBSTuYbNYEgO5ARCCX+5R4S6deXgIDAPBgNVHRMBAf8EBTAD" +
            "AQH/MBsGA1UdEQQUMBKHBMAAAgGCCnJlbmV3LnRlc3QwCgYIKoZIzj0EAwIDSQAwRgIhAKlyKfFTBLLWnyXkC4JlwURGiW5V7yg7" +
            "JJ5DLmkH4fMBAiEA3AxszV2kLBJtuWcDaUWFHxWzSdhpd8r0PaATGu+v428="
        const val SAN_WIDER =
            "MIIBqDCCAU6gAwIBAgIUJVSAoz/OcA48tM1zcPAIqLrhMrUwCgYIKoZIzj0EAwIwFTETMBEGA1UEAwwKcmVuZXcudGVzdDAgFw0y" +
            "NjEyMjYxMzMxMDBaGA8yMTI2MTIwMjEzMzEwMFowFTETMBEGA1UEAwwKcmVuZXcudGVzdDBZMBMGByqGSM49AgEGCCqGSM49AwEH" +
            "A0IABDIrEaSlSHt+zg0R1dK70U9N2HBlAojpm/r3EuMrjWChB6EGGDgbNlYPMngsXjFLVP8bW8Q2KmJa4lsnRWOHO1CjejB4MB0G" +
            "A1UdDgQWBBSTuYbNYEgO5ARCCX+5R4S6deXgIDAfBgNVHSMEGDAWgBSTuYbNYEgO5ARCCX+5R4S6deXgIDAPBgNVHRMBAf8EBTAD" +
            "AQH/MCUGA1UdEQQeMByCCnJlbmV3LnRlc3SHBMAAAgGCCGFueS5ob3N0MAoGCCqGSM49BAMCA0gAMEUCIQCfEl/uehn2LHRUNMFC" +
            "iTuDl/IfozJVycgwYuhPlJtxRQIgY/oBjID268XSffQ+DSgtOCxLKMH30unWFV7JuG0C4jQ="
        const val SAN_OTHER =
            "MIIBljCCATygAwIBAgIUUZiPTeJDJB5oUA1vuSjhrEbq/jgwCgYIKoZIzj0EAwIwFTETMBEGA1UEAwwKcmVuZXcudGVzdDAgFw0y" +
            "NjEyMjYxMzMxMDBaGA8yMTI2MTIwMjEzMzEwMFowFTETMBEGA1UEAwwKcmVuZXcudGVzdDBZMBMGByqGSM49AgEGCCqGSM49AwEH" +
            "A0IABDIrEaSlSHt+zg0R1dK70U9N2HBlAojpm/r3EuMrjWChB6EGGDgbNlYPMngsXjFLVP8bW8Q2KmJa4lsnRWOHO1CjaDBmMB0G" +
            "A1UdDgQWBBSTuYbNYEgO5ARCCX+5R4S6deXgIDAfBgNVHSMEGDAWgBSTuYbNYEgO5ARCCX+5R4S6deXgIDAPBgNVHRMBAf8EBTAD" +
            "AQH/MBMGA1UdEQQMMAqCCGFueS5ob3N0MAoGCCqGSM49BAMCA0gAMEUCIQCdEpGinLGRw4Y+9JxvLHuhjAKE0hA/RvE5QaxWRTZy" +
            "WQIgbzyOgeHJFk3WHtRNzSzGkph0bPSPZ/g/GJhbsgOpFO0="
        const val SAN_NONE =
            "MIIBgTCCASegAwIBAgIUV0PbhSd7NigbN2dC6Tlwn/1jQyowCgYIKoZIzj0EAwIwFTETMBEGA1UEAwwKcmVuZXcudGVzdDAgFw0y" +
            "NjEyMjYxMzMxMDBaGA8yMTI2MTIwMjEzMzEwMFowFTETMBEGA1UEAwwKcmVuZXcudGVzdDBZMBMGByqGSM49AgEGCCqGSM49AwEH" +
            "A0IABDIrEaSlSHt+zg0R1dK70U9N2HBlAojpm/r3EuMrjWChB6EGGDgbNlYPMngsXjFLVP8bW8Q2KmJa4lsnRWOHO1CjUzBRMB0G" +
            "A1UdDgQWBBSTuYbNYEgO5ARCCX+5R4S6deXgIDAfBgNVHSMEGDAWgBSTuYbNYEgO5ARCCX+5R4S6deXgIDAPBgNVHRMBAf8EBTAD" +
            "AQH/MAoGCCqGSM49BAMCA0gAMEUCIAX6UqLfMVOK+ZmwGsdZX+fKvbbZ4wS6A/1fdqZvAxSWAiEAoCsJUtOIivNsn0V0PuKDSsAI" +
            "CkzueR62LdCUjWLS4Fk="
        const val SIGNED =
            "MIIBeDCCAR6gAwIBAgIBBzAKBggqhkjOPQQDAjATMREwDwYDVQQDDAhPdGhlci1DQTAgFw0yNjEyMjYxMzMxMDBaGA8yMTI2MTIw" +
            "MjEzMzEwMFowFTETMBEGA1UEAwwKcmVuZXcudGVzdDBZMBMGByqGSM49AgEGCCqGSM49AwEHA0IABDIrEaSlSHt+zg0R1dK70U9N" +
            "2HBlAojpm/r3EuMrjWChB6EGGDgbNlYPMngsXjFLVP8bW8Q2KmJa4lsnRWOHO1CjXzBdMBsGA1UdEQQUMBKCCnJlbmV3LnRlc3SH" +
            "BMAAAgEwHQYDVR0OBBYEFJO5hs1gSA7kBEIJf7lHhLp15eAgMB8GA1UdIwQYMBaAFJgWS+N8EcVhDkdExDywLWqxxW4OMAoGCCqG" +
            "SM49BAMCA0gAMEUCICMJ69LqTrJTmVm0BDNH1gNpm4GeeGFavK05lZJO3CjbAiEAxiCEKJL1F1aILqmaEL5hn5uKeVcDWldK7X5b" +
            "Ewv/Krs="
        const val RENEW_FIRST =
            "MIIBXjCCAQOgAwIBAgIUEOZIzGI8TAWeAOxBUQGif2iws+YwCgYIKoZIzj0EAwIwFTETMBEGA1UEAwwKcmVuZXcudGVzdDAgFw0y" +
            "NjEyMjYxMTQyNTlaGA8yMTI2MTIwMjExNDI1OVowFTETMBEGA1UEAwwKcmVuZXcudGVzdDBZMBMGByqGSM49AgEGCCqGSM49AwEH" +
            "A0IABAA5xgQs+hgF3yC0VSUtFlxjDiK1PxCa3PP+DgVKL/dndVKW12RFPcmAp311mtzQ8tOXe2yVLa7gzzjDWDgHqnOjLzAtMAwG" +
            "A1UdEwEB/wQCMAAwHQYDVR0OBBYEFCUcJWdUu/wkTaIYN3VdkteoDgSTMAoGCCqGSM49BAMCA0kAMEYCIQDIR1vkiQ04v/AUSNWD" +
            "9uz+wklK6+fsNx1f0MMerDYIKQIhAIyLRveoyTt/xHvxpTQZNtqCANPkXyj8QlnhVWxh3kP7"
        const val RENEWED =
            "MIIBXTCCAQOgAwIBAgIUUyZBaqYeae+xe+hX4VDzu/UK07swCgYIKoZIzj0EAwIwFTETMBEGA1UEAwwKcmVuZXcudGVzdDAgFw0y" +
            "NjEyMjYxMTQyNTlaGA8yMTI2MTIwMjExNDI1OVowFTETMBEGA1UEAwwKcmVuZXcudGVzdDBZMBMGByqGSM49AgEGCCqGSM49AwEH" +
            "A0IABAA5xgQs+hgF3yC0VSUtFlxjDiK1PxCa3PP+DgVKL/dndVKW12RFPcmAp311mtzQ8tOXe2yVLa7gzzjDWDgHqnOjLzAtMAwG" +
            "A1UdEwEB/wQCMAAwHQYDVR0OBBYEFCUcJWdUu/wkTaIYN3VdkteoDgSTMAoGCCqGSM49BAMCA0gAMEUCIQDJu8KcfgOZPSk/UQnv" +
            "/fLaOQp3iPhfEL4VmVFqq5elHgIgQAozRNkEdbv8+n2emKBxP2BHKWKYHkhBmOt1bsg4iS4="
        const val PLAIN_FIRST =
            "MIIBTzCB9aADAgECAhRkNUxuQ2XbTXTSZnJm9chqActtRDAKBggqhkjOPQQDAjAVMRMwEQYDVQQDDApyZW5ldy50ZXN0MCAXDTI2" +
            "MTIyNjExNDMxMloYDzIxMjYxMjAyMTE0MzEyWjAVMRMwEQYDVQQDDApyZW5ldy50ZXN0MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcD" +
            "QgAEADnGBCz6GAXfILRVJS0WXGMOIrU/EJrc8/4OBUov92d1UpbXZEU9yYCnfXWa3NDy05d7bJUtruDPOMNYOAeqc6MhMB8wHQYD" +
            "VR0OBBYEFCUcJWdUu/wkTaIYN3VdkteoDgSTMAoGCCqGSM49BAMCA0kAMEYCIQDpaxFqosjKdnwEf0i5L5f5X+mvr9GJGdDgTyBv" +
            "Gu5biQIhANKXB10QUQQY7OrptLsNjPOhw2ikeFEh1eoqq5BeioBV"
        const val PLAIN_RENEWED =
            "MIIBTzCB9aADAgECAhRozB+RKT6IP054CMIz/uYezD8EEDAKBggqhkjOPQQDAjAVMRMwEQYDVQQDDApyZW5ldy50ZXN0MCAXDTI2" +
            "MTIyNjExNDMxMloYDzIxMjYxMjAyMTE0MzEyWjAVMRMwEQYDVQQDDApyZW5ldy50ZXN0MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcD" +
            "QgAEADnGBCz6GAXfILRVJS0WXGMOIrU/EJrc8/4OBUov92d1UpbXZEU9yYCnfXWa3NDy05d7bJUtruDPOMNYOAeqc6MhMB8wHQYD" +
            "VR0OBBYEFCUcJWdUu/wkTaIYN3VdkteoDgSTMAoGCCqGSM49BAMCA0kAMEYCIQCVIlLkm6X004138fcro4GMOu2S4mpOqv0bHU8m" +
            "S+YvRAIhAIppR8OYx0o0wWigV/5YxGYdfdU7tP22MSr7TpH2kYyc"
        const val OTHER_KEY =
            "MIIBXDCCAQOgAwIBAgIUd4KTWC3Q5WOMs/7+X9qnvvvktDAwCgYIKoZIzj0EAwIwFTETMBEGA1UEAwwKcmVuZXcudGVzdDAgFw0y" +
            "NjEyMjYxMTQyNTlaGA8yMTI2MTIwMjExNDI1OVowFTETMBEGA1UEAwwKcmVuZXcudGVzdDBZMBMGByqGSM49AgEGCCqGSM49AwEH" +
            "A0IABLs6ysyL7PM6b5kJjqTJ8qmY5Bd4RYZUMJxlgKbdUcl3/yaVEoyVabcSc2fA4g1q9iXTEJ2EssI0INCUxWC3T7ejLzAtMAwG" +
            "A1UdEwEB/wQCMAAwHQYDVR0OBBYEFGiJZnIpP9uDxbnkGC1OvjjfyPsdMAoGCCqGSM49BAMCA0cAMEQCIEE+FzrcEgUAOl2Q10FZ" +
            "Zy4A4J2h7c+N2RGfhnbSLKNIAiBa7aqA/J89f510J2BeEnVzAv91otGXkYpCVov4GGFaCw=="
        const val OTHER_NAME =
            "MIIBXjCCAQOgAwIBAgIUEfu3ZcySfq8VYTGXcweuGOKLjpUwCgYIKoZIzj0EAwIwFTETMBEGA1UEAwwKb3RoZXIudGVzdDAgFw0y" +
            "NjEyMjYxMTQyNTlaGA8yMTI2MTIwMjExNDI1OVowFTETMBEGA1UEAwwKb3RoZXIudGVzdDBZMBMGByqGSM49AgEGCCqGSM49AwEH" +
            "A0IABAA5xgQs+hgF3yC0VSUtFlxjDiK1PxCa3PP+DgVKL/dndVKW12RFPcmAp311mtzQ8tOXe2yVLa7gzzjDWDgHqnOjLzAtMAwG" +
            "A1UdEwEB/wQCMAAwHQYDVR0OBBYEFCUcJWdUu/wkTaIYN3VdkteoDgSTMAoGCCqGSM49BAMCA0kAMEYCIQCyw6BLMAh/6Y5z6c5s" +
            "UWRFSoK2VSiyzE+Tj0Xus5rZpwIhAI+3NJoCTE497QiEZVEq246wuzkMofhwAzrRJJwnqj5y"
        const val OTHER_SIGNER =
            "MIIBfzCCASSgAwIBAgIUEjTzCHmrl9zmbyFCl7TVq11YopgwCgYIKoZIzj0EAwIwFTETMBEGA1UEAwwKcmVuZXcudGVzdDAgFw0y" +
            "NjEyMjYxMTQyNTlaGA8yMTI2MTIwMjExNDI1OVowFTETMBEGA1UEAwwKcmVuZXcudGVzdDBZMBMGByqGSM49AgEGCCqGSM49AwEH" +
            "A0IABAA5xgQs+hgF3yC0VSUtFlxjDiK1PxCa3PP+DgVKL/dndVKW12RFPcmAp311mtzQ8tOXe2yVLa7gzzjDWDgHqnOjUDBOMAwG" +
            "A1UdEwEB/wQCMAAwHQYDVR0OBBYEFCUcJWdUu/wkTaIYN3VdkteoDgSTMB8GA1UdIwQYMBaAFGiJZnIpP9uDxbnkGC1OvjjfyPsd" +
            "MAoGCCqGSM49BAMCA0kAMEYCIQCK4wafTrQ5VSgwOWqn+LECc4CX4m/xJ0ldAHoG0TBVoAIhAIWAv/MA05j0y3yIr2SrSqIVqgw9" +
            "K15eVSCz7dKQvW5g"
        const val RENEWED_EXPIRED =
            "MIIBSDCB7qADAgECAgEBMAoGCCqGSM49BAMCMBUxEzARBgNVBAMMCnJlbmV3LnRlc3QwHhcNMTYwMTAxMDAwMDAwWhcNMTcwMTAx" +
            "MDAwMDAwWjAVMRMwEQYDVQQDDApyZW5ldy50ZXN0MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEADnGBCz6GAXfILRVJS0WXGMO" +
            "IrU/EJrc8/4OBUov92d1UpbXZEU9yYCnfXWa3NDy05d7bJUtruDPOMNYOAeqc6MvMC0wDAYDVR0TAQH/BAIwADAdBgNVHQ4EFgQU" +
            "JRwlZ1S7/CRNohg3dV2S16gOBJMwCgYIKoZIzj0EAwIDSQAwRgIhAJs7cbGQZrj0TEFnVQq938YqgRGq+Btyp6d7RVUAA2PYAiEA" +
            "0MBxjF1EI7IOhMgelNGfN4DVUdcBKoDq02FkjTx1Lns="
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
        const val LEAF =
            "MIIBbTCCARKgAwIBAgIUGD+5AAKA2JFJa+lqX+iyNQBlXkYwCgYIKoZIzj0EAwIwHjEcMBoGA1UEAwwTbGVhZi5hY2NlcHRlZC5s" +
            "b2NhbDAgFw0yNjEyMjYxMDE3MjRaGA8yMTI2MTIwMjEwMTcyNFowHjEcMBoGA1UEAwwTbGVhZi5hY2NlcHRlZC5sb2NhbDBZMBMG" +
            "ByqGSM49AgEGCCqGSM49AwEHA0IABMB2WGfo2FdEkoTFbcDsBimMCDmYrUKlcROHy/V+uj6JPc7/zu35YnuqfaIy2+G/ZkYYLulE" +
            "t/uh4xwYRa5/Q9KjLDAqMAkGA1UdEwQCMAAwHQYDVR0OBBYEFOEjnDoIsxMZpeaPwyq5JfhGJSEHMAoGCCqGSM49BAMCA0kAMEYC" +
            "IQD7PPh6YGBQfLeyNPtMFQux/gN8bjUNMbss4kbHl0zquAIhAIX/Vd/IX2+jOaiqzJyeuC/Yfx06dT96p8a8zKHEPLgy"
        const val CHILD_OF_LEAF =
            "MIIBbzCCARagAwIBAgIBAjAKBggqhkjOPQQDAjAeMRwwGgYDVQQDDBNsZWFmLmFjY2VwdGVkLmxvY2FsMB4XDTI2MTIyNjEwMTcy" +
            "NFoXDTI3MDEyNTEwMTcyNFowFjEUMBIGA1UEAwwLY2hpbGQubG9jYWwwWTATBgcqhkjOPQIBBggqhkjOPQMBBwNCAAQFgFiJJimV" +
            "OEmlJkS4tLSWLjB//mlGImaN6NVdY6cBtw+OuR+W58AbMyp1XWZrkqyphD4uTUixo+9JWrrn5d4Wo00wSzAJBgNVHRMEAjAAMB0G" +
            "A1UdDgQWBBTf2MZCsEPTJ4Hqs5NXlUBVsW4uBTAfBgNVHSMEGDAWgBThI5w6CLMTGaXmj8MquSX4RiUhBzAKBggqhkjOPQQDAgNH" +
            "ADBEAiBuBjyaVLjYIv3sHZtmSvB0uj9jvzj1BgaPTIkWb+cd3wIgXUMykbSiNO4MGn+vJr8YBsSSiWz238bLhtiNB+JQEr4="
        const val OLD_ROOT =
            "MIIBITCByQIUUUMrVrR/9WQi9aobsEyca4lDhFMwCgYIKoZIzj0EAwIwEzERMA8GA1UEAwwIT2xkIFJvb3QwIBcNMjYxMjI2MTAx" +
            "NzI0WhgPMjEyNjEyMDIxMDE3MjRaMBMxETAPBgNVBAMMCE9sZCBSb290MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEfM+S4pby" +
            "rMZ3oERPrBdk8RQvUHzenu53xoPOODLJ16ox7QuXPrTRxuKkNlSq0pXQFkhvKNfP7x9G3j7z0v9h8DAKBggqhkjOPQQDAgNHADBE" +
            "AiArIrjGT1nAcI+sdi0G+XdvQXNivkz26HYSjpE7wGStOwIgDVpVEO9HhcaI7gHi94mUP9tNwJtlmW8Vjv9x1LH6GPc="
        const val CHILD_OF_OLD_ROOT =
            "MIIBgTCCASegAwIBAgIBAzAKBggqhkjOPQQDAjATMREwDwYDVQQDDAhPbGQgUm9vdDAeFw0yNjEyMjYxMDE3MjVaFw0yNzAxMjUx" +
            "MDE3MjVaMBkxFzAVBgNVBAMMDm9sZGNoaWxkLmxvY2FsMFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE8ZxVLTVMZYZrR8XDJTjx" +
            "DXDnsO+jfMjVw2+2wY/MMq98vtuRk1azL4qfYTJ15JW0FXW8QtpOvgp5lxk54XPkvqNmMGQwCQYDVR0TBAIwADAdBgNVHQ4EFgQU" +
            "p+6yPO4JELxLF/dNfuh8+EZ/G/cwOAYDVR0jBDEwL6EXpBUwEzERMA8GA1UEAwwIT2xkIFJvb3SCFFFDK1a0f/VkIvWqG7BMnGuJ" +
            "Q4RTMAoGCCqGSM49BAMCA0gAMEUCIHp+RqbrIbO8MBSnwpFnpcbII4LM1lrzUyX+rMJFwMpzAiEAxfsk4wkuLLJz3sHwlUUP67xC" +
            "07JlYYSXiGAaz8LokCY="
    }
}
