package nl.hnogames.domoticzapi.Utils;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.URL;

/** For a request with a private value: says where it may go over plain http. */
public interface PlainHttpGuard {
    /**
     * Asked on the network thread for every connection, so also for each retry and resend. The connection is made to
     * the address given here and to no other; it is never resolved again. Throws a [PlainHttpRefusedException] when
     * nothing may be sent now.
     */
    InetAddress address(String host) throws IOException;

    /** As {@link #address}, with how to connect there. This is what a connection asks. */
    default Route route(String host) throws IOException {
        return new Route(address(host), null);
    }

    /** Opens a connection through the network which was checked. */
    interface Via {
        HttpURLConnection open(URL url, Proxy proxy) throws IOException;
    }

    final class Route {
        private final InetAddress address;
        private final Via via;

        /** [via] is null when the connection is left to the system. */
        public Route(InetAddress address, Via via) {
            this.address = address;
            this.via = via;
        }

        public InetAddress getAddress() {
            return address;
        }

        public Via getVia() {
            return via;
        }
    }
}
