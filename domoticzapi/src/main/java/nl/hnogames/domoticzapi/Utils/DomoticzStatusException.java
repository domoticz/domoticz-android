package nl.hnogames.domoticzapi.Utils;

import org.json.JSONObject;

/**
 * Thrown/delivered when Domoticz replies with "status":"ERR".
 */
public class DomoticzStatusException extends Exception {
    public DomoticzStatusException(String message) {
        super(message);
    }

    /** True when the reply carries "status":"ERR" (any case). Log-free so it can be unit tested. */
    public static boolean isError(JSONObject json) {
        return json != null && "ERR".equalsIgnoreCase(json.optString("status"));
    }

    /** An exception naming {@code command} when the reply is an ERR reply, otherwise null. */
    public static DomoticzStatusException check(JSONObject json, String command) {
        return isError(json) ? new DomoticzStatusException(command + " returned status ERR") : null;
    }
}
