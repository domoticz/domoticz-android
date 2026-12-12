package nl.hnogames.domoticz.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SendNotificationInputTest {
    @Test fun fcmFirstAndNotDuplicated() {
        assertEquals(listOf("fcm", "email", "http"), SendNotificationInput.systems(listOf("email", "fcm", "http", "email")))
    }

    @Test fun nullAndBlankNamesSkipped() {
        assertEquals(listOf("fcm", "email"), SendNotificationInput.systems(listOf(null, " ", "email")))
        assertEquals(listOf("fcm"), SendNotificationInput.systems(emptyList()))
    }

    @Test fun joinUsesSemicolon() {
        assertEquals("fcm;email", SendNotificationInput.join(listOf("fcm", "email")))
        assertEquals("fcm", SendNotificationInput.join(listOf("fcm")))
    }
}
