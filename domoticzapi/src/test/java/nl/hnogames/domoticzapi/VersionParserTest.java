package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONException;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import nl.hnogames.domoticzapi.Containers.VersionInfo;
import nl.hnogames.domoticzapi.Interfaces.VersionReceiver;
import nl.hnogames.domoticzapi.Parsers.VersionParser;

public class VersionParserTest {
    private final List<String> versions = new ArrayList<>();
    private final List<Exception> errors = new ArrayList<>();
    private final VersionParser parser = new VersionParser(new VersionReceiver() {
        @Override
        public void onReceiveVersion(VersionInfo version) {
            versions.add(version.getVersion());
        }

        @Override
        public void onError(Exception error) {
            errors.add(error);
        }
    });

    @Test
    public void aVersionIsReceived() {
        parser.parseResult("{\"version\":\"2025.1\"}");
        assertEquals("2025.1", versions.get(0));
        assertTrue(errors.isEmpty());
    }

    @Test
    public void anUnreadableReplyIsAnError() {
        parser.parseResult("<html></html>");
        parser.parseResult("{\"HaveUpdate\":\"perhaps\"}");
        assertTrue(versions.isEmpty());
        assertEquals(2, errors.size());
        assertTrue(errors.get(0) instanceof JSONException);
    }
}
