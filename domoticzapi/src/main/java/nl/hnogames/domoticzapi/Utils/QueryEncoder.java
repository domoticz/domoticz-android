package nl.hnogames.domoticzapi.Utils;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

/** Encodes values that are appended to a Domoticz query string by hand (passcode, seccode). */
public final class QueryEncoder {
    private QueryEncoder() {
    }

    /** URL-encodes {@code value} as UTF-8 ({@code &}, {@code #}, spaces and non-ASCII are escaped). */
    public static String encodeQueryValue(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return value;
        }
    }
}
