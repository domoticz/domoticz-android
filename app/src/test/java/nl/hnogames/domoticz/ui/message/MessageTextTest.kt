package nl.hnogames.domoticz.ui.message

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MessageTextTest {
    private fun safe(text: String?, vararg hosts: String) = MessageText.safe(text, hosts.toList(), "generic")

    private fun hidden(text: String, vararg hosts: String) = assertEquals(text, "generic", safe(text, *hosts))

    private fun told(text: String, vararg hosts: String) = assertEquals(text, safe(text, *hosts))

    @Test
    fun addressesAreNotShown() {
        hidden("Failed to connect to https://example.org/json.htm")
        hidden("see market://details?id=x")
        hidden("No route to 192.168.1.25.")
        hidden("connect to /10.0.0.2:8080 failed")
        hidden("Timeout at fe80::1ff:fe23:4567:890a")
        hidden("Timeout at ::1")
        hidden("Timeout at 2001:db8:0:0:0:0:2:1")
    }

    @Test
    fun theHostOfTheServerIsNotShown() {
        hidden("Unable to resolve host \"home.example.org\"", "home.example.org")
        hidden("No answer from HOME.example.org.", "home.example.org")
        hidden("Unable to resolve host \"nas\": none", "nas")
        hidden("Unable to resolve host \"domoticz\"", "domoticz")
        hidden("Refused by domoticz:8080", "domoticz")
        told("Domoticz does not answer", "domoticz")
        told("Home is switched on", "home")
        hidden("Unable to resolve host \"home\"", "home")
        told("Canasta is switched on", "nas")
        told("Written to home.example.organisation", "home.example.org")
    }

    @Test
    fun otherTextIsShownAsItIs() {
        told("Kitchen switched on at 12:34:56")
        told("Version 2024.7 is there")
        told("Std::string")
        told("Lamp added to favorites", "home.example.org")
        assertEquals("", safe(null))
    }

    @Test
    fun theHostOfAStoredAddress() {
        assertEquals("example.org", MessageText.hostOf("https://user:pass@example.org:443/path"))
        assertEquals("example.org", MessageText.hostOf("example.org/domoticz"))
        assertEquals("fe80::1", MessageText.hostOf("http://[fe80::1]:8080"))
        assertEquals("fe80::1", MessageText.hostOf("fe80::1"))
        assertEquals("nas", MessageText.hostOf(" nas:8080 "))
        assertNull(MessageText.hostOf(""))
        assertNull(MessageText.hostOf(null))
    }
}
