package nl.hnogames.domoticz.utils

import android.content.SharedPreferences
import nl.hnogames.domoticz.service.DeviceControlGate
import nl.hnogames.domoticz.theme.AppTheme
import nl.hnogames.domoticz.theme.ThemeManager
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.billing.StoreAnswer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy

/** What reads a stored premium choice, with premium ended and not. */
class PremiumGatesTest {
    @Before fun free() {
        EntitlementRepository.resetForTest()
        EntitlementRepository.paid = false
    }

    @After fun reset() = EntitlementRepository.resetForTest()

    private fun ended() = EntitlementRepository.apply(StoreAnswer(requestDate = 1, present = false))

    /** Every read gives [value]. */
    private fun stored(value: Any) = Proxy.newProxyInstance(
        javaClass.classLoader, arrayOf(SharedPreferences::class.java),
    ) { _, _, _ -> value } as SharedPreferences

    @Test fun aDeviceControlIsOnlyRefusedOncePremiumHasEnded() {
        // the store has not answered yet
        assertFalse(DeviceControlGate.refuses())
        ended()
        assertTrue(DeviceControlGate.refuses())
    }

    @Test fun aStoredSwitchReadsAsOffOncePremiumHasEnded() {
        assertTrue(SharedPrefUtil.premiumChoice(stored(true), "key"))
        ended()
        assertFalse(SharedPrefUtil.premiumChoice(stored(true), "key"))
    }

    @Test fun aStoredThemeReadsAsTheDefaultOncePremiumHasEnded() {
        val prefs = stored(AppTheme.ALT1.index)
        assertEquals(AppTheme.ALT1, ThemeManager.currentTheme(prefs))
        ended()
        assertEquals(AppTheme.DEFAULT, ThemeManager.currentTheme(prefs))
    }

    private fun source(path: String) =
        File("src/main/java/nl/hnogames/domoticz/$path").readText().replace("\r", "")

    /** Neither class can be made without a running app, so their source is read. */
    @Test fun theGettersAndTheDeviceControlsAskTheseGates() {
        val prefs = source("utils/SharedPrefUtil.java")
        listOf(
            "addCameraToDashboard", "isMultiServerEnabled", "enableCustomSorting", "getAlwaysOn", "getAutoRefresh",
            "showCustomWear", "isTalkBackEnabled",
        ).forEach {
            assertTrue(it, Regex("boolean $it\\(\\) \\{\\s*return premiumChoice\\(").containsMatchIn(prefs))
        }
        assertTrue(source("service/CustomControlService.java").contains("if (DeviceControlGate.refuses())"))
    }
}
