package nl.hnogames.domoticzapi.Utils;

/**
 * The server answered with a redirect to a request which may only go to the address that was checked. It was not
 * followed.
 */
public class RedirectedException extends Exception {
    public RedirectedException() {
        super("The server redirected");
    }
}
