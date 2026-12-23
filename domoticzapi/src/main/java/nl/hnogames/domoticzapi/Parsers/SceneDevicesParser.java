package nl.hnogames.domoticzapi.Parsers;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

import nl.hnogames.domoticzapi.Interfaces.JSONParserInterface;
import nl.hnogames.domoticzapi.Interfaces.SceneDevicesReceiver;

/** Reads the getscenedevices reply. A row without a device idx fails the whole reply: a member must not go unseen. */
public class SceneDevicesParser implements JSONParserInterface {

    private final SceneDevicesReceiver receiver;

    public SceneDevicesParser(SceneDevicesReceiver receiver) {
        this.receiver = receiver;
    }

    @Override
    public void parseResult(String result) {
        List<Integer> ids = new ArrayList<>();
        try {
            JSONArray rows = new JSONArray(result);
            for (int i = 0; i < rows.length(); i++) {
                ids.add(rows.getJSONObject(i).getInt("DevRealIdx"));
            }
        } catch (JSONException e) {
            receiver.onError(e);
            return;
        }
        receiver.onReceiveSceneDevices(ids);
    }

    @Override
    public void onError(Exception error) {
        receiver.onError(error);
    }
}
