package nl.hnogames.domoticzapi.Utils;

import static org.junit.Assert.assertEquals;

import com.android.volley.ParseError;
import com.android.volley.TimeoutError;

import org.json.JSONException;
import org.junit.Test;

public class RequestLogTest {
    @Test
    public void aParseErrorDoesNotQuoteTheReply() {
        assertEquals("ParseError (JSONException)", RequestRules.describeForLog(
                new ParseError(new JSONException("Value s3cret of type java.lang.String"))));
        assertEquals("TimeoutError", RequestRules.describeForLog(new TimeoutError()));
    }
}
