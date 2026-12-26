package nl.hnogames.domoticzapi.Interfaces;

import java.util.ArrayList;

import nl.hnogames.domoticzapi.Containers.HardwareInfo;

public interface HardwareReceiver {
    void onReceiveHardware(ArrayList<HardwareInfo> hardware);

    void onError(Exception error);
}
