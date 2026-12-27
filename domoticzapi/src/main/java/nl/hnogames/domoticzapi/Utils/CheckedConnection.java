package nl.hnogames.domoticzapi.Utils;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.IDN;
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
     * following a redirect, and with the host as it was written in the Host header, in ASCII. Android's
     * HttpURLConnection (OkHttp) only adds a Host header of its own when there is none. [opener] is used when the
     * guard names no way of its own.
     */
    static HttpURLConnection open(URL url, PlainHttpGuard guard, Opener opener) throws IOException {
        String header = hostHeader(url);
        PlainHttpGuard.Route route = guard.route(url.getHost());
        String literal = route.getAddress().getHostAddress();
        // a zone belongs to a link-local address only, and cannot be written into a URL here
        int zone = literal.indexOf('%');
        if (zone >= 0) literal = literal.substring(0, zone);
        URL checked = new URL(url.getProtocol(), literal, url.getPort(), url.getFile());
        HttpURLConnection connection = route.getVia() != null
                ? route.getVia().open(checked, Proxy.NO_PROXY)
                : opener.open(checked, Proxy.NO_PROXY);
        connection.setRequestProperty("Host", header);
        connection.setInstanceFollowRedirects(false);
        return connection;
    }

    private static String hostHeader(URL url) throws PlainHttpRefusedException {
        String authority = url.getAuthority();
        String written = authority.substring(authority.lastIndexOf('@') + 1);
        if (written.chars().allMatch(c -> c > ' ' && c < 127)) return written;
        try {
            String host = IDN.toASCII(url.getHost());
            return url.getPort() < 0 ? host : host + ":" + url.getPort();
        } catch (IllegalArgumentException e) {
            // without the name: it is not to be logged
            throw new PlainHttpRefusedException();
        }
    }
}
