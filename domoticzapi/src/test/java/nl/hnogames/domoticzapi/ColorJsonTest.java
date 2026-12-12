package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;

import java.net.URLDecoder;

import org.junit.Test;

import nl.hnogames.domoticzapi.Utils.ColorJson;

public class ColorJsonTest {
    @Test
    public void fieldOrderAndValues() {
        assertEquals("{\"m\":3,\"t\":0,\"r\":1,\"g\":2,\"b\":3,\"cw\":0,\"ww\":0}", ColorJson.json(3, 0, 1, 2, 3, 0, 0));
    }

    @Test
    public void valuesAreClamped() {
        assertEquals("{\"m\":3,\"t\":0,\"r\":255,\"g\":0,\"b\":255,\"cw\":0,\"ww\":255}", ColorJson.json(3, -4, 300, -1, 255, -9, 1000));
    }

    @Test
    public void encodedRoundTrips() throws Exception {
        String enc = ColorJson.build(3, 0, 10, 20, 30, 0, 0);
        assertEquals(false, enc.contains("{"));
        assertEquals(false, enc.contains("\""));
        assertEquals(ColorJson.json(3, 0, 10, 20, 30, 0, 0), URLDecoder.decode(enc, "UTF-8"));
    }
}
