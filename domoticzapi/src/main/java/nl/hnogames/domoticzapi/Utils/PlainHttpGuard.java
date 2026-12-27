package nl.hnogames.domoticzapi.Utils;

import java.io.IOException;
import java.net.InetAddress;

/** For a request with a private value: says where it may go over plain http. */
public interface PlainHttpGuard {
    /**
     * Asked on the network thread for every connection, so also for each retry and resend. The connection is made to
     * the address given here and to no other; it is never resolved again. Throws a [PlainHttpRefusedException] when
     * nothing may be sent now.
     */
    InetAddress address(String host) throws IOException;
}
