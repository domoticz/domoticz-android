package nl.hnogames.domoticzapi.Utils;

import java.io.IOException;

/** A private value was not sent over plain http. The message holds no address. */
public class PlainHttpRefusedException extends IOException {
    public PlainHttpRefusedException() {
        super("Not sent over plain http");
    }
}
