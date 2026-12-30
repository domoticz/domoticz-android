package nl.hnogames.domoticz.permissions

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.permissions.PermissionRegistry.AUDIO
import nl.hnogames.domoticz.permissions.PermissionRegistry.BACKGROUND
import nl.hnogames.domoticz.permissions.PermissionRegistry.BT_CONNECT
import nl.hnogames.domoticz.permissions.PermissionRegistry.BT_SCAN
import nl.hnogames.domoticz.permissions.PermissionRegistry.CAMERA
import nl.hnogames.domoticz.permissions.PermissionRegistry.COARSE
import nl.hnogames.domoticz.permissions.PermissionRegistry.FINE
import nl.hnogames.domoticz.permissions.PermissionRegistry.LOCAL_NETWORK
import nl.hnogames.domoticz.permissions.PermissionRegistry.NOTIFICATIONS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionRegistryTest {
    private fun spec(f: Feature, sdk: Int) = PermissionRegistry.specFor(f, sdk)

    private fun eval(f: Feature, sdk: Int, granted: Set<String>, denied: Set<String> = emptySet()) =
        PermissionRegistry.evaluate(spec(f, sdk), { it in granted }, { it in denied })

    @Test
    fun geofence_hasBackgroundFrom29() {
        assertNull(spec(Feature.GEOFENCE, 26).background)
        assertNull(spec(Feature.GEOFENCE, 28).background)
        for (sdk in listOf(29, 30, 31, 33, 34, 37)) assertEquals(BACKGROUND, spec(Feature.GEOFENCE, sdk).background)
        assertEquals(listOf(FINE, COARSE), spec(Feature.GEOFENCE, 26).foreground)
        assertTrue(spec(Feature.GEOFENCE, 34).backgroundRequired)
    }

    @Test
    fun bluetoothStarter_needsConnectOnlyFrom31() {
        for (sdk in listOf(26, 29, 30)) {
            assertTrue(spec(Feature.BLUETOOTH_TRIGGER, sdk).foreground.isEmpty())
            assertEquals(FeatureStatus.NOT_APPLICABLE, eval(Feature.BLUETOOTH_TRIGGER, sdk, emptySet()))
        }
        for (sdk in listOf(31, 33, 34, 37)) assertEquals(listOf(BT_CONNECT), spec(Feature.BLUETOOTH_TRIGGER, sdk).foreground)
    }

    @Test
    fun beacon_scanAndLocationFrom31_locationBelow() {
        assertEquals(listOf(FINE, COARSE), spec(Feature.BEACON, 30).foreground)
        assertEquals(listOf(BT_SCAN, FINE, COARSE), spec(Feature.BEACON, 31).foreground)
        assertTrue(spec(Feature.BEACON, 33).extras.contains(NOTIFICATIONS))
        assertTrue(spec(Feature.BEACON, 32).extras.isEmpty())
        assertFalse(spec(Feature.BEACON, 34).backgroundRequired)
    }

    @Test
    fun notificationsAndLocalNetwork_onlyOnNewEnoughApi() {
        assertEquals(FeatureStatus.NOT_APPLICABLE, eval(Feature.NOTIFICATIONS, 32, emptySet()))
        assertEquals(listOf(NOTIFICATIONS), spec(Feature.NOTIFICATIONS, 33).foreground)
        assertEquals(FeatureStatus.NOT_APPLICABLE, eval(Feature.LOCAL_NETWORK, 36, emptySet()))
        assertEquals(listOf(LOCAL_NETWORK), spec(Feature.LOCAL_NETWORK, 37).foreground)
    }

    @Test
    fun cameraAndSpeech_sameOnAllVersions() {
        for (sdk in listOf(26, 29, 30, 31, 33, 34, 37)) {
            assertEquals(listOf(CAMERA), spec(Feature.QR_SCAN, sdk).foreground)
            assertEquals(listOf(AUDIO), spec(Feature.SPEECH, sdk).foreground)
        }
    }

    @Test
    fun status_askableThenPermanentlyDenied() {
        assertEquals(FeatureStatus.ASKABLE, eval(Feature.QR_SCAN, 34, emptySet()))
        assertEquals(FeatureStatus.PERMANENTLY_DENIED, eval(Feature.QR_SCAN, 34, emptySet(), setOf(CAMERA)))
        assertEquals(FeatureStatus.GRANTED, eval(Feature.QR_SCAN, 34, setOf(CAMERA)))
    }

    @Test
    fun status_approximateLocationIsPartial() {
        assertEquals(FeatureStatus.PARTIAL, eval(Feature.GEOFENCE, 34, setOf(COARSE)))
        assertFalse(FeatureStatus.PARTIAL.isUsable)
    }

    @Test
    fun status_geofenceNeedsBackgroundOn29Plus_notBelow() {
        val fg = setOf(FINE, COARSE)
        assertEquals(FeatureStatus.GRANTED, eval(Feature.GEOFENCE, 28, fg))
        assertEquals(FeatureStatus.PARTIAL, eval(Feature.GEOFENCE, 29, fg))
        assertEquals(FeatureStatus.GRANTED, eval(Feature.GEOFENCE, 29, fg + BACKGROUND))
    }

    @Test
    fun status_optionalBackgroundDoesNotBlock() {
        val granted = setOf(FINE, COARSE)
        assertEquals(FeatureStatus.GRANTED, eval(Feature.LOCAL_SSID, 34, granted))
        assertTrue(PermissionRegistry.backgroundMissing(spec(Feature.LOCAL_SSID, 34)) { it in granted })
        assertFalse(PermissionRegistry.backgroundMissing(spec(Feature.LOCAL_SSID, 28)) { it in granted })
    }

    @Test
    fun status_fineOnlyIsEnoughWithoutCoarse() {
        assertEquals(FeatureStatus.GRANTED, eval(Feature.LOCAL_SSID, 34, setOf(FINE)))
    }

    @Test
    fun locationSensors_needPreciseLocationAllTheTime() {
        val fg = setOf(FINE, COARSE)
        for (sdk in listOf(26, 28, 29, 30, 37)) {
            val s = spec(Feature.SENSOR_LOCATION, sdk)
            assertEquals(fg.toList(), s.foreground)
            assertEquals(if (sdk >= 29) BACKGROUND else null, s.background)
            assertTrue(s.requiresPrecise && s.backgroundRequired)
            assertEquals(FeatureStatus.ASKABLE, eval(Feature.SENSOR_LOCATION, sdk, emptySet()))
            assertEquals(FeatureStatus.PARTIAL, eval(Feature.SENSOR_LOCATION, sdk, setOf(COARSE)))
            assertEquals(
                if (sdk >= 29) FeatureStatus.PARTIAL else FeatureStatus.GRANTED,
                eval(Feature.SENSOR_LOCATION, sdk, fg)
            )
            assertEquals(FeatureStatus.GRANTED, eval(Feature.SENSOR_LOCATION, sdk, fg + BACKGROUND))
        }
    }

    @Test
    fun anExplainedRequestSkipsOnlyTheSheetWhichExplains() {
        assertNull(PermissionManager.rationaleMode(permanent = false, approximate = false, explained = true))
        assertEquals(PermissionRationaleSheet.MODE_REQUEST, PermissionManager.rationaleMode(false, false, false))
        assertEquals(PermissionRationaleSheet.MODE_PRECISE, PermissionManager.rationaleMode(false, true, true))
        assertEquals(PermissionRationaleSheet.MODE_SETTINGS, PermissionManager.rationaleMode(true, false, true))
    }

    @Test
    fun carSensors_askTheCarPermissionOnEveryApi() {
        for (sdk in listOf(26, 30, 37)) {
            val fuel = spec(Feature.SENSOR_CAR_FUEL, sdk)
            val mileage = spec(Feature.SENSOR_CAR_MILEAGE, sdk)
            assertEquals(listOf("com.google.android.gms.permission.CAR_FUEL"), fuel.foreground)
            assertEquals(listOf("com.google.android.gms.permission.CAR_MILEAGE"), mileage.foreground)
            assertNull(fuel.background)
            assertNull(mileage.background)
        }
        assertEquals(
            R.string.perm_need_car_fuel,
            PermissionReconciler.missingLabelOf(listOf(PermissionRegistry.CAR_FUEL), false),
        )
        assertEquals(
            R.string.perm_need_car_mileage,
            PermissionReconciler.missingLabelOf(listOf(PermissionRegistry.CAR_MILEAGE), false),
        )
    }

    @Test
    fun aCarPermissionWhichThePhoneDoesNotKnowMakesTheFeatureUnavailable() {
        val none = { _: String -> false }
        assertFalse(PermissionRegistry.available(spec(Feature.SENSOR_CAR_FUEL, 30), none))
        assertFalse(PermissionRegistry.available(spec(Feature.SENSOR_CAR_MILEAGE, 30), none))
        assertTrue(PermissionRegistry.available(spec(Feature.SENSOR_CAR_FUEL, 30)) { true })
        // Android's own permissions are not looked up
        assertTrue(PermissionRegistry.available(spec(Feature.SENSOR_LOCATION, 30), none))
    }

    @Test
    fun everyFeatureHasSpecOnEveryApi() {
        for (f in Feature.values()) for (sdk in listOf(26, 29, 30, 31, 33, 34, 37)) {
            val s = spec(f, sdk)
            assertEquals(f, s.feature)
            if (s.background != null) assertTrue(s.disclosure != 0)
        }
    }
}
