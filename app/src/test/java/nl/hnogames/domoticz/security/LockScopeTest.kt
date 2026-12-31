package nl.hnogames.domoticz.security

import nl.hnogames.domoticz.MainActivity
import nl.hnogames.domoticz.SettingsActivity
import nl.hnogames.domoticz.permissions.PermissionRequestActivity
import nl.hnogames.domoticz.service.NFCServiceActivity
import nl.hnogames.domoticz.widgets.GraphWidgetTapActivity
import org.junit.Assert.assertEquals
import org.junit.Test

class LockScopeTest {

    private class Opened : NotTheApp

    @Test
    fun screensWithNothingOfTheUsersAreExempt() {
        listOf(
            NFCServiceActivity::class.java,
            GraphWidgetTapActivity::class.java,
            PermissionRequestActivity::class.java,
            Opened::class.java,
        ).forEach { assertEquals(it.name, LockScope.EXEMPT, LockScope.of(it)) }
    }

    @Test
    fun theCoverIsNeverCovered() = assertEquals(LockScope.COVER, LockScope.of(LockActivity::class.java))

    @Test
    fun everythingElseIsCovered() {
        listOf(MainActivity::class.java, SettingsActivity::class.java, Any::class.java)
            .forEach { assertEquals(it.name, LockScope.COVERED, LockScope.of(it)) }
    }
}
