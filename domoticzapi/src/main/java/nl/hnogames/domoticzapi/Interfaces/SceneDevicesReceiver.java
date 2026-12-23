package nl.hnogames.domoticzapi.Interfaces;

import java.util.List;

public interface SceneDevicesReceiver {

    void onReceiveSceneDevices(List<Integer> deviceIds);

    void onError(Exception error);
}
