package nl.hnogames.domoticzapi.Utils;

/**
 * A request whose URL Volley may not write to the log. Volley logs getUrl() and toString() after a request was sent (an
 * unexpected response code, a slow request), and those URLs can hold a passcode, push token or variable value.
 */
interface LogSafeRequest {
    /** While sending, getUrl() is the real URL; after that only the part that may be logged. */
    void hideUrl(boolean hide);
}
