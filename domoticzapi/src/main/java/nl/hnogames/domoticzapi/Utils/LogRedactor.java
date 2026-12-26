package nl.hnogames.domoticzapi.Utils;

import java.util.regex.Pattern;

/**
 * Removes secrets (passcodes, security codes, basic-auth credentials) from request URLs before they are logged.
 */
public final class LogRedactor {
    private static final Pattern QUERY_SECRET = Pattern.compile("(?i)([?&](?:passcode|seccode|password|username|senderid|vvalue|pwd|user|token)=)[^&#\\s]+");
    private static final Pattern USER_INFO = Pattern.compile("(?i)(https?://)[^/@\\s]*@");

    private static final Pattern PLAIN_PARAM = Pattern.compile("(?:type|param|idx|rid)=[A-Za-z0-9_.-]*");

    private LogRedactor() {
    }

    /**
     * The part of a request URL that may be logged by others: the address, path and which command it is. Every other
     * parameter is left out, so a new one with a secret in it needs no change here.
     */
    public static String forLog(String url) {
        if (url == null) return null;
        String result = USER_INFO.matcher(url).replaceAll("$1***@");
        int end = 0;
        while (end < result.length() && result.charAt(end) != '?' && result.charAt(end) != '#') end++;
        if (end == result.length()) return result;
        StringBuilder log = new StringBuilder(result.substring(0, end)).append('?');
        boolean left = false;
        for (String part : result.substring(end + 1).split("[&#]")) {
            if (PLAIN_PARAM.matcher(part).matches()) log.append(part).append('&');
            else left = true;
        }
        if (left) return log.append("***").toString();
        return log.substring(0, log.length() - 1);
    }

    public static String redactUrl(String url) {
        if (url == null) return null;
        String result = QUERY_SECRET.matcher(url).replaceAll("$1***");
        return USER_INFO.matcher(result).replaceAll("$1***@");
    }
}
