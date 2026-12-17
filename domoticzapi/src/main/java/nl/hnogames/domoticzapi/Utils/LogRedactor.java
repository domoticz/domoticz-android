package nl.hnogames.domoticzapi.Utils;

import java.util.regex.Pattern;

/**
 * Removes secrets (passcodes, security codes, basic-auth credentials) from request URLs before they are logged.
 */
public final class LogRedactor {
    private static final Pattern QUERY_SECRET = Pattern.compile("(?i)([?&](?:passcode|seccode|password|username)=)[^&#\\s]+");
    private static final Pattern USER_INFO = Pattern.compile("(?i)(https?://)[^/@\\s]*@");

    private LogRedactor() {
    }

    public static String redactUrl(String url) {
        if (url == null) return null;
        String result = QUERY_SECRET.matcher(url).replaceAll("$1***");
        return USER_INFO.matcher(result).replaceAll("$1***@");
    }
}
