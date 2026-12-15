package nl.hnogames.domoticzapi.Utils;

/**
 * Thrown/delivered when Domoticz replies with "status":"ERR".
 */
public class DomoticzStatusException extends Exception {
    public DomoticzStatusException(String message) {
        super(message);
    }
}
