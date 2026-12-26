package nl.hnogames.domoticz.billing

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Without a configured store nothing is fetched, and configuring it takes the running app: so the source is read. */
class PaidStoreTest {
    @Test fun thePaidFlavourDoesNotConfigureTheStore() {
        val source = File("src/main/java/nl/hnogames/domoticz/app/AppController.java").readText()
            .substringAfter("public void HandleSubscriptions() {")
        assertTrue(source.substringBefore("Purchases.configure(").contains("if (!BuildConfig.NEW_VERSION)"))
    }
}
