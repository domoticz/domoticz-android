package nl.hnogames.domoticzapi.Interfaces;

public interface ServerLocationReceiver {
    /** NaN for a coordinate which the reply lacks or which cannot be read. */
    void onReceiveLocation(double latitude, double longitude);

    void onError(Exception error);
}
