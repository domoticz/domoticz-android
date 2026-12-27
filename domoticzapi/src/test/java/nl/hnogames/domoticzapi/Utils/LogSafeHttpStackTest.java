package nl.hnogames.domoticzapi.Utils;

import com.android.volley.Request;
import com.android.volley.toolbox.HttpResponse;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.Assert.assertEquals;

/** The stack against a server on this machine which answers /start with a redirect. */
public class LogSafeHttpStackTest {
    private final List<String> asked = new CopyOnWriteArrayList<>();

    private void serve(ServerSocket server) {
        while (!server.isClosed()) {
            try (Socket socket = server.accept()) {
                BufferedReader in = new BufferedReader(
                        new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
                String first = in.readLine();
                if (first == null) continue;
                String line = in.readLine();
                while (line != null && !line.isEmpty()) line = in.readLine();
                asked.add(first.split(" ")[1]);
                String head = first.contains("/start") ? "302 Found\r\nLocation: /elsewhere" : "200 OK";
                OutputStream out = socket.getOutputStream();
                out.write(("HTTP/1.1 " + head + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
                        .getBytes(StandardCharsets.US_ASCII));
                out.flush();
            } catch (IOException e) {
                // the server was closed
            }
        }
    }

    private int send(boolean staysAtAddress) throws Exception {
        asked.clear();
        try (ServerSocket server = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))) {
            Thread thread = new Thread(() -> serve(server));
            thread.start();
            SafeJsonRequest request = new SafeJsonRequest(Request.Method.GET,
                    "http://127.0.0.1:" + server.getLocalPort() + "/start", response -> {
            }, error -> {
            });
            if (staysAtAddress) request.stayAtAddress(null);
            HttpResponse response = new LogSafeHttpStack().executeRequest(request, Collections.emptyMap());
            return response.getStatusCode();
        }
    }

    @Test
    public void aRequestWhichStaysAtItsAddressFollowsNoRedirect() throws Exception {
        assertEquals(302, send(true));
        assertEquals(Collections.singletonList("/start"), asked);
    }

    @Test
    public void anyOtherRequestFollowsItAsBefore() throws Exception {
        assertEquals(200, send(false));
        assertEquals(2, asked.size());
    }
}
