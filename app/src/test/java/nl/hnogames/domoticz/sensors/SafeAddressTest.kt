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
        assertEquals(AddressVerdict.VPN, check("http://192.168.1.2:8080", HomeVerdict.VPN))
        assertEquals(AddressVerdict.NOT_SECURE, check("http://public.local:80", HomeVerdict.NOT_SET))
    }

    @Test
    fun homeIsACableATunnelOrAHomeWifi() {
        fun wifi(name: String?) = PhoneNetwork(wifiName = { name })
        val names = setOf("Home", "\"Cabin\"")
        val table = listOf(
            Triple(PhoneNetwork(tunnel = true), null, HomeVerdict.HOME),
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
    fun theVerdictAndTheNetworkToBindFollowWhatTheVpnDoes() {
        val networks = mapOf(
            "home" to PhoneNetwork(wifiName = { "Home" }),
            "hotel" to PhoneNetwork(wifiName = { "Hotel" }),
            "vpn" to PhoneNetwork(),
        )
        fun choose(vpn: VpnRoute?, active: String = "vpn", underlying: String? = "home") =
            HomeConnection.choose(vpn, active, underlying, setOf("Home")) { networks.getValue(it) }
                .let { it.verdict to it.via }
        assertEquals(HomeVerdict.HOME to "home", choose(null, active = "home", underlying = null))
        assertEquals(HomeVerdict.AWAY to "hotel", choose(null, active = "hotel", underlying = null))
        assertEquals(HomeVerdict.HOME to "vpn", choose(VpnRoute.CARRIES_HOME))
        assertEquals(HomeVerdict.VPN to null, choose(VpnRoute.HOLDS))
        assertEquals(HomeVerdict.HOME to null, choose(VpnRoute.PAST))
        assertEquals(HomeVerdict.AWAY to null, choose(VpnRoute.PAST, underlying = "hotel"))
        assertEquals(HomeVerdict.AWAY to null, choose(VpnRoute.PAST, underlying = null))
    }

    @Test
    fun atTheMomentOfConnectingTheNameIsResolvedOnceAndCheckedAgain() {
        var answer = addresses("fd00::2", "192.168.1.2")
        var home = HomeVerdict.HOME
        var lookups = 0
        val asked = mutableListOf<InetAddress>()
        val guard = SafeAddress.guard({
            asked += it
            HomeCheck(home)
        }) {
            lookups++
            answer
        }
        assertEquals(InetAddress.getByName("192.168.1.2"), guard.address("nas"))
        assertEquals(1, lookups)
        assertEquals(listOf(InetAddress.getByName("192.168.1.2")), asked)
        for (refused in listOf<() -> Unit>(
            { answer = addresses("93.184.216.34") },
            { answer = addresses("192.168.1.2", "93.184.216.34") },
            { answer = emptyArray() },
            { answer = addresses("192.168.1.2"); home = HomeVerdict.AWAY },
            { home = HomeVerdict.NOT_SET },
            { home = HomeVerdict.VPN },
        )) {
            refused()
            assertThrows(PlainHttpRefusedException::class.java) { guard.address("nas") }
        }
    }

    @Test
    fun aLinkLocalAddressIsOnlyTakenWhenThereIsNoOther() {
        fun taken(vararg literals: String): InetAddress {
            var asked: InetAddress? = null
            val found = SafeAddress.guard({ asked = it; HomeCheck(HomeVerdict.HOME) }) { addresses(*literals) }
                .address("nas")
            assertEquals(found, asked)
            var checked: InetAddress? = null
            SafeAddress.check("http://nas:80", { checked = it; HomeVerdict.HOME }) { addresses(*literals) }
            assertEquals(found, checked)
            return found
        }
        assertEquals(InetAddress.getByName("fd00::2"), taken("fe80::2", "fd00::2"))
        assertEquals(InetAddress.getByName("fd00::2"), taken("169.254.1.2", "fd00::2"))
        assertEquals(InetAddress.getByName("fe80::2"), taken("fe80::2"))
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
