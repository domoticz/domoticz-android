package nl.hnogames.domoticzapi.Utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CheckedConnectionTest {
    private static final class Recorded extends HttpURLConnection {
        final Map<String, String> set = new HashMap<>();

        Recorded(URL url) {
            super(url);
        }

        @Override
        public void setRequestProperty(String key, String value) {
            set.put(key, value);
        }

        @Override
        public void connect() {
        }

        @Override
        public void disconnect() {
        }

        @Override
        public boolean usingProxy() {
            return false;
        }
    }

    private final List<String> asked = new ArrayList<>();
    private final List<Proxy> proxies = new ArrayList<>();

    private Recorded open(String url, String address) throws IOException {
        return (Recorded) CheckedConnection.open(new URL(url), host -> {
            asked.add(host);
            return InetAddress.getByName(address);
        }, (to, proxy) -> {
            proxies.add(proxy);
            return new Recorded(to);
        });
    }

    @Test
    public void connectsToTheCheckedAddressAndKeepsTheNameInTheHostHeader() throws Exception {
        Recorded connection = open("http://nas.local:8080/json.htm?a=1%202", "192.168.1.5");
        assertEquals("http://192.168.1.5:8080/json.htm?a=1%202", connection.getURL().toString());
        assertEquals("nas.local:8080", connection.set.get("Host"));
        assertEquals(Collections.singletonList("nas.local"), asked);
        assertEquals(Collections.singletonList(Proxy.NO_PROXY), proxies);
        assertFalse(connection.getInstanceFollowRedirects());

        connection = open("http://nas/x", "fd00::2");
        assertEquals("[fd00:0:0:0:0:0:0:2]", connection.getURL().getHost());
        assertEquals(-1, connection.getURL().getPort());
        assertEquals("nas", connection.set.get("Host"));
    }

    @Test
    public void aRefusalOpensNothing() throws Exception {
        try {
            CheckedConnection.open(new URL("http://nas/x"), host -> {
                throw new PlainHttpRefusedException();
            }, (to, proxy) -> {
                proxies.add(proxy);
                return null;
            });
            fail();
        } catch (PlainHttpRefusedException expected) {
            assertTrue(proxies.isEmpty());
        }
    }

    /** A system proxy without an exclusion would otherwise get the whole URL. */
    @Test
    public void aSystemProxyIsNotUsed() throws Exception {
        ProxySelector before = ProxySelector.getDefault();
        List<URI> proxied = new ArrayList<>();
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            server.setSoTimeout(5000);
            ProxySelector.setDefault(new ProxySelector() {
                @Override
                public List<Proxy> select(URI uri) {
                    proxied.add(uri);
                    return Collections.singletonList(
                            new Proxy(Proxy.Type.HTTP, new InetSocketAddress("127.0.0.1", 1)));
                }

                @Override
                public void connectFailed(URI uri, SocketAddress address, IOException e) {
                }
            });
            List<String> received = Collections.synchronizedList(new ArrayList<>());
            Thread answering = new Thread(() -> {
                try (Socket socket = server.accept()) {
                    BufferedReader reader = new BufferedReader(
                            new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
                    for (String line; (line = reader.readLine()) != null && !line.isEmpty(); ) received.add(line);
                    socket.getOutputStream().write(
                            "HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                                    .getBytes(StandardCharsets.US_ASCII));
                } catch (IOException ignored) {
                }
            });
            answering.start();
            HttpURLConnection connection = CheckedConnection.open(
                    new URL("http://name.invalid:" + server.getLocalPort() + "/x"),
                    host -> InetAddress.getByName("127.0.0.1"),
                    (to, proxy) -> (HttpURLConnection) to.openConnection(proxy));
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            assertEquals(200, connection.getResponseCode());
            answering.join(5000);
            assertEquals("GET /x HTTP/1.1", received.get(0));
            assertTrue(proxied.isEmpty());
        } finally {
            ProxySelector.setDefault(before);
        }
    }

    @Test
    public void aNameWithOtherLettersGoesAsAsciiIntoTheHostHeader() throws Exception {
        Recorded connection = open("http://b\u00fccher.local:8080/x", "192.168.1.5");
        assertEquals("xn--bcher-kva.local:8080", connection.set.get("Host"));
        assertEquals("xn--bcher-kva", open("http://b\u00fccher/x", "192.168.1.5").set.get("Host"));
    }

    @Test
    public void aNameWhichCannotBeWrittenIsRefusedWithoutSayingIt() {
        StringBuilder name = new StringBuilder("\u00fc");
        for (int i = 0; i < 70; i++) name.append('a');
        try {
            open("http://" + name + "/x", "192.168.1.5");
            fail();
        } catch (IOException e) {
            assertTrue(e instanceof PlainHttpRefusedException);
            assertFalse(e.getMessage().contains("aaa"));
            assertNull(e.getCause());
            assertTrue(proxies.isEmpty());
        }
    }

    @Test
    public void theCheckedNetworkOpensTheConnection() throws Exception {
        List<URL> through = new ArrayList<>();
        PlainHttpGuard guard = new PlainHttpGuard() {
            @Override
            public InetAddress address(String host) throws IOException {
                return route(host).getAddress();
            }

            @Override
            public Route route(String host) throws IOException {
                return new Route(InetAddress.getByName("192.168.1.5"), (to, proxy) -> {
                    through.add(to);
                    proxies.add(proxy);
                    return new Recorded(to);
                });
            }
        };
        HttpURLConnection connection = CheckedConnection.open(new URL("http://nas/x"), guard, (to, proxy) -> {
            throw new AssertionError("not through the checked network");
        });
        assertEquals("http://192.168.1.5/x", through.get(0).toString());
        assertEquals(Collections.singletonList(Proxy.NO_PROXY), proxies);
        assertFalse(connection.getInstanceFollowRedirects());
    }

    @Test
    public void onlyPlainHttpWithAGuardIsOpenedAsGuarded() throws Exception {
        PlainHttpGuard guard = host -> InetAddress.getByName("192.168.1.5");
        CheckedConnection.Opener opener = (to, proxy) -> new Recorded(to);
        assertNull(LogSafeSend.guarded(new URL("http://nas/x"), null, opener));
        assertNull(LogSafeSend.guarded(new URL("https://nas/x"), guard, opener));
        assertEquals("192.168.1.5",
                LogSafeSend.guarded(new URL("HTTP://nas/x"), guard, opener).getURL().getHost());
    }

    @Test
    public void onlyAPrivateValueIsGuarded() {
        SafeJsonRequest request = new SafeJsonRequest(0, "http://h/x", null, null);
        assertNull(LogSafeSend.guardOf(request));
        PlainHttpGuard guard = host -> InetAddress.getByName("127.0.0.1");
        request.stayAtAddress(guard);
        assertTrue(guard == LogSafeSend.guardOf(request));
    }
}
