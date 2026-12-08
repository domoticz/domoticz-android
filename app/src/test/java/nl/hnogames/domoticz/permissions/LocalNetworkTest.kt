package nl.hnogames.domoticz.permissions

import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalNetworkTest {
    private fun local(u: String) = LocalNetwork.isLocalHost(u)

    @Test
    fun ipv4PrivateRangesAndBoundaries() {
        for (h in listOf("10.0.0.0", "10.255.255.255", "127.0.0.1", "192.168.0.1", "192.168.255.255",
            "172.16.0.1", "172.31.255.255", "169.254.1.1", "100.64.0.0", "100.127.255.255")) assertTrue(h, local(h))
        for (h in listOf("9.255.255.255", "11.0.0.0", "172.15.255.255", "172.32.0.0", "192.167.1.1", "192.169.1.1",
            "169.253.1.1", "100.63.255.255", "100.128.0.0", "8.8.8.8", "1.1.1.1", "256.1.1.1", "1.2.3")) assertFalse(h, local(h))
    }

    @Test
    fun ipv6Literals() {
        for (h in listOf("::1", "[::1]", "[::1]:8080", "fd00::1", "[fc00::1]:443", "[fdff:ffff::1]", "fe80::1",
            "[fe80::1%eth0]:8080", "[febf::1]", "https://[fd12:3456::1]:8443/domoticz")) assertTrue(h, local(h))
        for (h in listOf("[2001:db8::1]", "2606:4700::1111", "[fec0::1]", "[fe00::1]", "[fbff::1]", "[fe00::1]:80")) assertFalse(h, local(h))
    }

    @Test
    fun suffixesAndSingleLabels() {
        for (h in listOf("localhost", "nas.local", "pi.lan", "x.home", "box.internal", "domoticz", "pi:8080", "http://pi/")) assertTrue(h, local(h))
        assertTrue(local("HTTP://NAS.LOCAL:8080/x"))
    }

    @Test
    fun publicHostsAndEmpty() {
        for (h in listOf("example.com", "https://my.domain.org:8443/path", "locals.com", "notlocal", "a.b.c.d")) {
            if (h == "notlocal") assertTrue(h, local(h)) else assertFalse(h, local(h))
        }
        assertFalse(local(""))
        assertFalse(local("   "))
        assertFalse(LocalNetwork.isLocalHost(null))
    }

    @Test
    fun hostParsing() {
        assertEquals("192.168.1.5", LocalNetwork.hostOf("http://user:pw@192.168.1.5:8080/x?y=1"))
        assertEquals("fe80::1", LocalNetwork.hostOf("[fe80::1%en0]:80"))
        assertEquals("fd00::1", LocalNetwork.hostOf("fd00::1"))
        assertEquals("example.com", LocalNetwork.hostOf("Example.com:443"))
        assertNull(LocalNetwork.hostOf("http://"))
        assertNull(LocalNetwork.hostOf(null))
    }

    @Test
    fun resolvedLiteralsNeverNeedDns() {
        assertTrue(LocalNetwork.isLocalHostResolved("10.1.2.3"))
        assertFalse(LocalNetwork.isLocalHostResolved("8.8.8.8"))
        assertFalse(LocalNetwork.isLocalHostResolved("[2001:db8::1]"))
    }

    @Test
    fun trailingDotIsStripped() {
        assertEquals("nas.local", LocalNetwork.hostOf("nas.local."))
        assertEquals("nas.local", LocalNetwork.hostOf("http://nas.local.:8080/x"))
        assertTrue(local("nas.local."))
    }

    @Test
    fun ipv6GuardRegex() {
        for (h in listOf("::1", "fd00::1", "fe80::1", "::ffff:1.2.3.4")) assertTrue(h, LocalNetwork.IPV6_LITERAL.matches(h))
        for (h in listOf("", "host:name", "fe80::1 x", "a:b/c", "g::1", "[::1]")) assertFalse(h, LocalNetwork.IPV6_LITERAL.matches(h))
        // Malformed strings with a colon are never treated as local (and never reach DNS)
        assertFalse(LocalNetwork.isLocalLiteralOrName("evil.example.com:x:y"))
        assertFalse(LocalNetwork.isLocalLiteralOrName("zz::1"))
    }

    @Test
    fun failureCacheUsesShortTtl() {
        var now = 1_000_000L
        val old = LocalNetwork.clock
        LocalNetwork.clock = { now }
        try {
            LocalNetwork.clearCache()
            LocalNetwork.cachePut("ok.example", local = true, success = true)
            LocalNetwork.cachePut("bad.example", local = false, success = false)
            assertEquals(true, LocalNetwork.cached("ok.example"))
            assertEquals(false, LocalNetwork.cached("bad.example"))
            now += LocalNetwork.FAILURE_TTL_MS + 1
            assertNull(LocalNetwork.cached("bad.example"))
            assertEquals(true, LocalNetwork.cached("ok.example"))
            now += 5 * 60 * 1000L
            assertNull(LocalNetwork.cached("ok.example"))
            assertTrue(!LocalNetwork.isLocalHost("ok.example"))
        } finally {
            LocalNetwork.clock = old
            LocalNetwork.clearCache()
        }
    }
}

class LocalNetworkResolveTest {
    private val lan = InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 1, 5))
    private val pub = InetAddress.getByAddress(byteArrayOf(8, 8, 8, 8))

    @org.junit.Before
    fun setUp() = LocalNetwork.clearCache()

    @org.junit.After
    fun tearDown() {
        LocalNetwork.resolveHost = { InetAddress.getAllByName(it) }
        LocalNetwork.clearCache()
    }

    @Test
    fun resolvesAndCaches() {
        val calls = java.util.concurrent.atomic.AtomicInteger()
        LocalNetwork.resolveHost = { calls.incrementAndGet(); arrayOf(lan) }
        assertTrue(LocalNetwork.isLocalHostResolved("https://nas.example.com"))
        assertTrue(LocalNetwork.isLocalHostResolved("https://nas.example.com"))
        assertEquals(1, calls.get())
        assertTrue(LocalNetwork.isLocalHost("https://nas.example.com"))
    }

    @Test
    fun publicAndFailure() {
        LocalNetwork.resolveHost = { arrayOf(pub) }
        assertFalse(LocalNetwork.isLocalHostResolved("a.example.com"))
        LocalNetwork.resolveHost = { throw java.net.UnknownHostException() }
        assertFalse(LocalNetwork.isLocalHostResolved("b.example.com"))
    }

    @Test
    fun concurrentLookupsShareOneResolution() {
        val calls = java.util.concurrent.atomic.AtomicInteger()
        val gate = java.util.concurrent.CountDownLatch(1)
        LocalNetwork.resolveHost = { calls.incrementAndGet(); gate.await(); arrayOf(lan) }
        val results = java.util.concurrent.CopyOnWriteArrayList<Boolean>()
        val threads = (1..3).map { Thread { results.add(LocalNetwork.isLocalHostResolved("c.example.com")) }.apply { start() } }
        Thread.sleep(300)
        gate.countDown()
        threads.forEach { it.join(3000) }
        assertEquals(1, calls.get())
        assertEquals(listOf(true, true, true), results.toList())
    }
}
