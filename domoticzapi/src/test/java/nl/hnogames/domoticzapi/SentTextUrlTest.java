package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.net.URLDecoder;
import java.util.LinkedHashMap;
import java.util.Map;

/** Typed text reaches the server as typed. */
public class SentTextUrlTest {
    private static final String TEXT = "a&b #1 + é=%20";

    /** The parameters as the server reads them. */
    private static Map<String, String> read(String query) throws Exception {
        Map<String, String> result = new LinkedHashMap<>();
        for (String part : query.substring(1).split("&")) {
            String[] pair = part.split("=", 2);
            result.put(pair[0], URLDecoder.decode(pair[1], "UTF-8"));
        }
        return result;
    }

    @Test
    public void notificationTextArrivesUnchanged() throws Exception {
        Map<String, String> sent = read(Domoticz.notificationQuery(TEXT, TEXT, "fcm;http"));
        assertEquals(TEXT, sent.get("subject"));
        assertEquals(TEXT, sent.get("body"));
        assertEquals("fcm;http", sent.get("subsystem"));
        assertEquals(3, sent.size());
    }

    @Test
    public void variableNameAndValueArriveUnchanged() throws Exception {
        Map<String, String> sent = read(Domoticz.userVariableQuery(7, TEXT, "2", TEXT));
        assertEquals(TEXT, sent.get("vname"));
        assertEquals(TEXT, sent.get("vvalue"));
        assertEquals("7", sent.get("idx"));
        assertEquals("2", sent.get("vtype"));
        assertEquals(4, sent.size());
    }
}
