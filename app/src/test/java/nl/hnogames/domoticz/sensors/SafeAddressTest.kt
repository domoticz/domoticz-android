package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticzapi.Utils.PlainHttpRefusedException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeoutException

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

    private fun check(origin: String?, home: HomeVerdict = HomeVerdict.HOME) =
        SafeAddress.check(origin, { home }, ::resolve)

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
    fun httpOnlyOnTheHomeNetworkHttpsAnywhere() {
        assertEquals(AddressVerdict.NOT_HOME, check("http://192.168.1.2:8080", HomeVerdict.AWAY))
        assertEquals(AddressVerdict.NO_HOME_WIFI, check("http://home:8080", HomeVerdict.NOT_SET))
        assertEquals(AddressVerdict.SAFE, check("https://home:443", HomeVerdict.AWAY))
        assertEquals(AddressVerdict.NOT_SECURE, check("http://public.local:80", HomeVerdict.NOT_SET))
    }

    @Test
    fun homeIsACableAVpnOrAHomeWifi() {
        fun wifi(name: String?) = PhoneNetwork(wifiName = { name })
        val names = setOf("Home", "\"Cabin\"")
        val table = listOf(
            Triple(PhoneNetwork(vpn = true), null, HomeVerdict.HOME),
            Triple(PhoneNetwork(ethernet = true), emptySet<String>(), HomeVerdict.HOME),
            Triple(wifi("\"Home\""), names, HomeVerdict.HOME),
            Triple(wifi("Cabin"), names, HomeVerdict.HOME),
            Triple(wifi("Hotel"), names, HomeVerdict.AWAY),
            Triple(wifi("<unknown ssid>"), names, HomeVerdict.AWAY),
            Triple(wifi(null), names, HomeVerdict.AWAY),
            Triple(PhoneNetwork(), names, HomeVerdict.AWAY),
            Triple(wifi("Home"), null, HomeVerdict.NOT_SET),
            Triple(PhoneNetwork(), emptySet<String>(), HomeVerdict.NOT_SET),
        )
        table.forEachIndexed { row, (network, homes, expected) ->
            assertEquals("row $row", expected, HomeConnection.decide(network, homes))
        }
    }

    @Test
    fun atTheMomentOfConnectingTheNameIsResolvedOnceAndCheckedAgain() {
        var answer = addresses("fd00::2", "192.168.1.2")
        var home = HomeVerdict.HOME
        var lookups = 0
        val guard = SafeAddress.guard({ home }) {
            lookups++
            answer
        }
        assertEquals(InetAddress.getByName("192.168.1.2"), guard.address("nas"))
        assertEquals(1, lookups)
        for (refused in listOf<() -> Unit>(
            { answer = addresses("93.184.216.34") },
            { answer = addresses("192.168.1.2", "93.184.216.34") },
            { answer = emptyArray() },
            { answer = addresses("192.168.1.2"); home = HomeVerdict.AWAY },
            { home = HomeVerdict.NOT_SET },
        )) {
            refused()
            assertThrows(PlainHttpRefusedException::class.java) { guard.address("nas") }
        }
    }

    @Test
    fun aLookupWhichTakesTooLongEnds() {
        val block = CountDownLatch(1)
        assertThrows(TimeoutException::class.java) {
            SafeAddress.lookUp("nas", 20) {
                block.await()
                emptyArray()
            }
        }
        block.countDown()
    }

    @Test
    fun whatCannotBeToldIsNotSafe() {
        for (origin in listOf(null, "", "nonsense", "ftp://192.168.1.2:21", "http://unknown.example:80",
            "http://none:80")) {
            assertEquals("$origin", AddressVerdict.UNKNOWN, check(origin))
        }
    }
}
