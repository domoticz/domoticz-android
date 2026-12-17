package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import nl.hnogames.domoticzapi.Utils.QueryEncoder;

public class QueryEncoderTest {
    @Test
    public void reservedCharactersAreEscaped() {
        assertEquals("a%26b", QueryEncoder.encodeQueryValue("a&b"));
        assertEquals("a%23b", QueryEncoder.encodeQueryValue("a#b"));
        assertEquals("a+b", QueryEncoder.encodeQueryValue("a b"));
    }

    @Test
    public void nonAsciiIsUtf8() {
        assertEquals("%C3%A9%E2%82%AC", QueryEncoder.encodeQueryValue("é€"));
    }

    @Test
    public void plainDigitsUntouched() {
        assertEquals("1234", QueryEncoder.encodeQueryValue("1234"));
    }
}
