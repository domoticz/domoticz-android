package nl.hnogames.domoticz.sensors

import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetAddress
import java.net.UnknownHostException

class SafeAddressTest {
    private fun addresses(vararg literals: String) = literals.map { InetAddress.getByName(it) }.toTypedArray()

    /** A literal is read without a lookup; names answer from the table. */
    private fun resolve(host: String): Array<InetAddress> = when (host) {
        "home" , "nas.local" -> addresses("192.168.1.2", "fd00::2")
        "mixed" -> addresses("192.168.1.2", "93.184.216.34")
        "public.local" -> addresses("93.184.216.34")
        "none" -> emptyArray()
        else -> if (host.first().isDigit() || host.startsWith("[")) addresses(host) else throw UnknownHostException()
    }

    private fun check(origin: String?) = SafeAddress.check(origin, ::resolve)

    @Test
    fun httpsIsAlwaysSafe() {
        assertEquals(AddressVerdict.SAFE, check("https://93.184.216.34:443"))
        assertEquals(AddressVerdict.SAFE, check("https://unknown.example:443"))
    }

    @Test
    fun httpOnlyWithinTheHomeNetwork() {
        for (host in listOf("192.168.1.2", "10.0.0.1", "172.16.0.1", "127.0.0.1", "100.64.0.1", "100.127.255.254",
            "[::1]", "[fe80::1]", "[fd00::1]", "home", "nas.local")) {
            assertEquals(host, AddressVerdict.SAFE, check("http://$host:8080"))
        }
        for (host in listOf("93.184.216.34", "100.128.0.1", "172.32.0.1", "[2001:db8::1]", "mixed", "public.local")) {
            assertEquals(host, AddressVerdict.NOT_SECURE, check("http://$host:8080"))
        }
    }

    @Test
    fun whatCannotBeToldIsNotSafe() {
        for (origin in listOf(null, "", "nonsense", "ftp://192.168.1.2:21", "http://unknown.example:80",
            "http://none:80")) {
            assertEquals("$origin", AddressVerdict.UNKNOWN, check(origin))
        }
    }
}
