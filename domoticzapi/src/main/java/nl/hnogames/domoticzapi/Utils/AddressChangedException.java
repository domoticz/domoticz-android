package nl.hnogames.domoticzapi.Utils;

/** Nothing was sent: the request would go to another address than the one which was checked. */
public class AddressChangedException extends Exception {
    public AddressChangedException() {
        super("The server address changed");
    }
}
