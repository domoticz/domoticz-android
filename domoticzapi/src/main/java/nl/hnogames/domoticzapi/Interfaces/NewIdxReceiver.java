package nl.hnogames.domoticzapi.Interfaces;

/** The idx of something that was just added to the server. */
public interface NewIdxReceiver {
    void onReceiveIdx(int idx);

    void onError(Exception error);
}
