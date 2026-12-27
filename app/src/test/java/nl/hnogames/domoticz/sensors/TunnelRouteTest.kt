package nl.hnogames.domoticz.sensors

import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetAddress

class TunnelRouteTest {
    private fun ip(literal: String) = InetAddress.getByName(literal).address

    private fun prefix(text: String) = text.split("/").let { Prefix(ip(it[0]), it[1].toInt()) }

    private fun routes(vararg text: String) =
        text.map { TunnelRoute(prefix(it.removePrefix("!")), !it.startsWith("!")) }

    private val own = listOf(prefix("10.8.0.2/32"), prefix("fd01::2/128"))
    private val hotel = listOf(prefix("192.168.1.34/24"), prefix("fd00::34/64"))
    private val elsewhere = listOf(prefix("172.20.0.5/20"))

    private fun carries(
        address: String,
        vararg routes: String,
        connected: List<Prefix>? = elsewhere,
        own: List<Prefix> = this.own,
    ) = Tunnel.carries(ip(address), routes(*routes), own, connected)

    @Test
    fun theLongestRouteWhichHoldsTheAddressDecides() {
        assertEquals(true, carries("192.168.1.25", "0.0.0.0/0"))
        assertEquals(true, carries("192.168.1.25", "192.168.1.0/24"))
        assertEquals(false, carries("192.168.1.25", "10.8.0.0/24", "192.168.2.0/24"))
        assertEquals(false, carries("192.168.1.25", "0.0.0.0/0", "!192.168.0.0/16"))
        assertEquals(true, carries("192.168.1.25", "!192.168.0.0/16", "192.168.1.25/32"))
        assertEquals(false, carries("192.168.1.25", "192.168.1.0/24", "!192.168.1.0/24"))
        assertEquals(false, carries("192.168.1.25"))
        // split in two halves, with the local ranges left out
        assertEquals(false, carries("192.168.1.25", "0.0.0.0/1", "128.0.0.0/2", "193.0.0.0/8"))
    }

    @Test
    fun aFamilyOnlyGoesInWithAnAddressAndARouteOfIt() {
        assertEquals(true, carries("fd00::25", "::/0"))
        assertEquals(true, carries("fd00::25", "fd00::/8"))
        assertEquals(false, carries("fd00::25", "0.0.0.0/0"))
        assertEquals(false, carries("192.168.1.25", "::/0"))
        assertEquals(false, carries("fd00::25", "!::/0"))
        // an unreachable route of an older Android, of which the kind cannot be asked
        assertEquals(false, carries("fd00::25", "::/0", own = listOf(prefix("10.8.0.2/32"))))
    }

    @Test
    fun whatIsDirectlyReachableNeedsAnExactRoute() {
        assertEquals(false, carries("192.168.1.25", "0.0.0.0/0", connected = hotel))
        assertEquals(false, carries("192.168.1.25", "192.168.0.0/16", connected = hotel))
        assertEquals(true, carries("192.168.1.25", "192.168.1.0/24", connected = hotel))
        assertEquals(true, carries("192.168.1.25", "192.168.1.25/32", connected = hotel))
        assertEquals(false, carries("fd00::25", "::/0", connected = hotel))
        assertEquals(true, carries("192.168.2.25", "0.0.0.0/0", connected = hotel))
    }

    @Test
    fun withoutKnownNetworksBesideItNothingIsCounted() {
        assertEquals(false, carries("192.168.1.25", "0.0.0.0/0", connected = null))
    }

    @Test
    fun theUnderlyingNetworkMustBeBeyondDoubt() {
        fun link(name: String, local: Boolean, validated: Boolean = true) = PhysicalLink(name, local, validated)
        assertEquals(null, Tunnel.underlying(emptyList<PhysicalLink<String>>()))
        assertEquals("mobile", Tunnel.underlying(listOf(link("mobile", false))))
        assertEquals("wifi", Tunnel.underlying(listOf(link("wifi", true, validated = false))))
        assertEquals("wifi", Tunnel.underlying(listOf(link("mobile", false), link("wifi", true))))
        assertEquals(null, Tunnel.underlying(listOf(link("mobile", false), link("wifi", true, validated = false))))
        assertEquals(null, Tunnel.underlying(listOf(link("cable", true), link("wifi", true))))
    }
}
