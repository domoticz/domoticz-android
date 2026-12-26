package nl.hnogames.domoticz.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * [PicassoUtil.providesOkHttpClient] takes its trust from the running app, which a unit test has not. So its source is
 * read: what [ImageHttpTest] proves about [ImageHttp] only holds for images while this is what builds their client.
 */
class PicassoWiringTest {
    private val source = File("src/main/java/nl/hnogames/domoticz/utils/PicassoUtil.java").readText()

    @Test fun imagesUseTheTrustAndTheNamesTheUserAccepted() {
        assertTrue(source.contains("ImageHttp.INSTANCE.client(certificates.getNonInteractive(),"))
        assertTrue(source.contains("certificates::getCertificate,"))
    }

    @Test fun aFailedImageIsLoggedWithoutWhatItsAddressHolds() {
        assertTrue(source.contains("LogRedactor.forLog(String.valueOf(uri))"))
        assertFalse(source.contains("redactUrl"))
    }

    @Test fun nothingElseDecidesOnACertificate() {
        listOf("sslSocketFactory", "hostnameVerifier", "TrustManager[", "new X509TrustManager", "new OkHttpClient")
            .forEach { assertFalse(it, source.contains(it)) }
    }
}
