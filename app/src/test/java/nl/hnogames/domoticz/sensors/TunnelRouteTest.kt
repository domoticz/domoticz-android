package nl.hnogames.domoticz.sensors

import android.net.RouteInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    fun onlyUnicastRoutesCarry() {
        assertEquals(true, HomeConnection.routeCarries(RouteInfo.RTN_UNICAST))
        assertEquals(false, HomeConnection.routeCarries(RouteInfo.RTN_THROW))
        assertEquals(false, HomeConnection.routeCarries(RouteInfo.RTN_UNREACHABLE))
        assertNull(HomeConnection.routeCarries(99))
    }

    @Test
    fun theLongestRouteWhichHoldsTheAddressDecides() {
        assertEquals(true, carries("192.168.1.25", "192.168.1.0/24"))
        assertEquals(true, carries("192.168.1.25", "0.0.0.0/0", "192.168.0.0/16"))
        assertEquals(false, carries("192.168.1.25", "10.8.0.0/24", "192.168.2.0/24"))
        assertEquals(false, carries("192.168.1.25", "0.0.0.0/0", "!192.168.0.0/16"))
        assertEquals(true, carries("192.168.1.25", "!192.168.0.0/16", "192.168.1.25/32"))
        assertEquals(false, carries("192.168.1.25", "192.168.1.0/24", "!192.168.1.0/24"))
        assertEquals(false, carries("192.168.1.25"))
    }

    @Test
    fun onlyARouteWithinAPrivateRangeCounts() {
        // a full tunnel, whole or in halves, can be that of a commercial VPN
        assertEquals(false, carries("192.168.1.25", "0.0.0.0/0"))
        assertEquals(false, carries("192.168.1.25", "0.0.0.0/1", "128.0.0.0/1"))
        assertEquals(false, carries("192.168.1.25", "192.0.0.0/8"))
        assertEquals(false, carries("192.168.1.25", "192.168.0.0/15"))
        assertEquals(true, carries("192.168.1.25", "192.168.0.0/16"))
        assertEquals(true, carries("10.1.2.3", "10.0.0.0/8"))
        assertEquals(true, carries("172.31.2.3", "172.16.0.0/12"))
        assertEquals(false, carries("172.31.2.3", "172.0.0.0/8"))
        assertEquals(true, carries("100.100.1.1", "100.64.0.0/10"))
        assertEquals(false, carries("100.100.1.1", "100.0.0.0/8"))
        // not a private address, however exact the route
        assertEquals(false, carries("8.8.8.8", "8.8.8.8/32"))
        assertEquals(false, carries("fd00::25", "::/0"))
        assertEquals(false, carries("fd00::25", "f000::/4"))
        assertEquals(true, carries("fd00::25", "fc00::/7"))
    }

    @Test
    fun aFamilyOnlyGoesInWithAnAddressAndARouteOfIt() {
        assertEquals(true, carries("fd00::25", "fd00::/8"))
        assertEquals(false, carries("fd00::25", "10.0.0.0/8"))
        assertEquals(false, carries("192.168.1.25", "fc00::/7"))
        assertEquals(false, carries("fd00::25", "!fd00::/8"))
        // an unreachable route of an older Android, of which the kind cannot be asked
        assertEquals(false, carries("fd00::25", "fd00::/8", own = listOf(prefix("10.8.0.2/32"))))
    }

    @Test
    fun whatIsDirectlyReachableNeedsAnExactRoute() {
        assertEquals(false, carries("192.168.1.25", "192.168.0.0/16", connected = hotel))
        assertEquals(true, carries("192.168.1.25", "192.168.1.0/24", connected = hotel))
        assertEquals(true, carries("192.168.1.25", "192.168.1.25/32", connected = hotel))
        assertEquals(false, carries("fd00::25", "fc00::/7", connected = hotel))
        assertEquals(true, carries("192.168.2.25", "192.168.0.0/16", connected = hotel))
    }

    @Test
    fun withoutKnownNetworksBesideItNothingIsCounted() {
        assertEquals(false, carries("192.168.1.25", "192.168.1.0/24", connected = null))
    }

    @Test
    fun aVpnWhichHoldsTheAddressWithoutLeadingHomeIsToldApart() {
        fun route(routes: List<TunnelRoute>?, connected: List<Prefix>? = elsewhere) =
            Tunnel.route(ip("192.168.1.25"), routes, own, connected)
        assertEquals(VpnRoute.CARRIES_HOME, route(routes("192.168.1.0/24")))
        assertEquals(VpnRoute.HOLDS, route(routes("0.0.0.0/0")))
        // a full tunnel on the home Wi-Fi, whose own range is more exact
        assertEquals(VpnRoute.HOLDS, route(routes("0.0.0.0/0"), connected = hotel))
        assertEquals(VpnRoute.HOLDS, route(routes("0.0.0.0/0", "!192.168.0.0/16")))
        assertEquals(VpnRoute.HOLDS, route(routes("192.168.0.0/16"), connected = null))
        assertEquals(VpnRoute.HOLDS, route(null))
        assertEquals(VpnRoute.PAST, route(routes("10.0.0.0/8", "!192.168.0.0/16")))
        assertEquals(VpnRoute.PAST, route(emptyList()))
    }

    @Test
    fun aRouteOfAnUnknownKindNeverLeadsHomeAndDoesHoldTheAddress() {
        val unknown = listOf(TunnelRoute(prefix("192.168.1.0/24"), null))
        assertEquals(false, Tunnel.carries(ip("192.168.1.25"), unknown, own, elsewhere))
        assertEquals(VpnRoute.HOLDS, Tunnel.route(ip("192.168.1.25"), unknown, own, elsewhere))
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
