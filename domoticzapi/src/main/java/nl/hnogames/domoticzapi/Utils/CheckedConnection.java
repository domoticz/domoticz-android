package nl.hnogames.domoticzapi.Utils;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.URL;

/** Apart from [LogSafeHttpStack], so it can be tested. */
final class CheckedConnection {
    interface Opener {
        HttpURLConnection open(URL url, Proxy proxy) throws IOException;
    }

    private CheckedConnection() {
    }

    /**
     * A plain http connection to the address which [guard] gives for the host of [url]: past any proxy, without
     * following a redirect, and with the host as it was written in the Host header. Android's HttpURLConnection
     * (OkHttp) only adds a Host header of its own when there is none.
     */
    static HttpURLConnection open(URL url, PlainHttpGuard guard, Opener opener) throws IOException {
        InetAddress address = guard.address(url.getHost());
        String literal = address.getHostAddress();
        // a zone belongs to a link-local address only, and cannot be written into a URL here
        int zone = literal.indexOf('%');
        if (zone >= 0) literal = literal.substring(0, zone);
        URL checked = new URL(url.getProtocol(), literal, url.getPort(), url.getFile());
        HttpURLConnection connection = opener.open(checked, Proxy.NO_PROXY);
        String authority = url.getAuthority();
        connection.setRequestProperty("Host", authority.substring(authority.lastIndexOf('@') + 1));
        connection.setInstanceFollowRedirects(false);
        return connection;
    }
}
