package nl.hnogames.domoticz.ui.servers

import nl.hnogames.domoticz.ui.servers.ServerAddressParser.Error
import nl.hnogames.domoticz.ui.servers.ServerAddressParser.Result
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ServerAddressParserTest {
    private fun ok(input: String) = (ServerAddressParser.parse(input) as Result.Ok).address

    private fun error(input: String) = (ServerAddressParser.parse(input) as Result.Failed).error

    @Test fun hostsAndPorts() {
        assertEquals(ServerAddress("192.168.1.2"), ok(" 192.168.1.2 "))
        assertEquals(ServerAddress("box.lan", 8080), ok("box.lan:8080"))
        assertEquals(ServerAddress("httpserver.lan"), ok("httpserver.lan"))
        assertEquals(ServerAddress("https"), ok("https"))
        assertEquals(ServerAddress("box", directory = "domoticz"), ok("box/domoticz/"))
    }

    @Test fun fullUrls() {
        assertEquals(ServerAddress("box", 8443, true, "a/b"), ok("HTTPS://box:8443/a/b/?x=1#/Dashboard"))
        assertEquals(ServerAddress("box", secure = false, directory = ""), ok("http://box/#/Dashboard"))
    }

    @Test fun ipv6GetsBrackets() {
        assertEquals(ServerAddress("[fe80::1]"), ok("fe80::1"))
        assertEquals(ServerAddress("[::1]", 8080, false, ""), ok("http://[::1]:8080"))
        assertEquals(Error.HOST, error("[::1"))
        assertEquals(Error.HOST, error("[::1]x"))
        assertEquals(Error.HOST, error("[box]"))
    }

    @Test fun theLoginLeavesTheAddress() {
        val address = ok("https://me:p%40ss+w@rd@box/dz")
        assertEquals(ServerAddress("box", null, true, "dz", "me", "p@ss+w@rd"), address)
        assertFalse(address.toString().contains("p@ss"))
        assertEquals(ServerAddress("box", username = "me"), ok("me@box"))
        // a / in an unencoded password must not end up as the folder
        assertEquals(Error.USER_INFO, error("http://me:pa/ss@box"))
        assertEquals(Error.USER_INFO, error("http://me:pa#ss@box"))
    }

    @Test fun errors() {
        assertEquals(Error.EMPTY, error("  "))
        assertEquals(Error.EMPTY, error("http://"))
        assertEquals(Error.SCHEME, error("ftp://box"))
        assertEquals(Error.HOST, error("my box"))
        assertEquals(Error.HOST, error(":8080"))
        assertEquals(Error.PORT, error("box:0"))
        assertEquals(Error.PORT, error("box:65536"))
        assertEquals(Error.PORT, error("box:abc"))
    }
}
