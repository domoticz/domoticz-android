package nl.hnogames.domoticzapi.Parsers;

import com.android.volley.ParseError;

import org.json.JSONException;

import java.util.ArrayList;

import nl.hnogames.domoticzapi.Containers.HardwareInfo;
import nl.hnogames.domoticzapi.Domoticz;
import nl.hnogames.domoticzapi.Interfaces.HardwareReceiver;
import nl.hnogames.domoticzapi.Interfaces.JSONParserInterface;
import nl.hnogames.domoticzapi.Utils.VirtualDeviceReplies;

public class HardwareParser implements JSONParserInterface {
    private final HardwareReceiver receiver;

    public HardwareParser(HardwareReceiver receiver) {
        this.receiver = receiver;
    }

    @Override
    public void parseResult(String result) {
        ArrayList<HardwareInfo> hardware;
        try {
            hardware = VirtualDeviceReplies.hardware(result);
        } catch (JSONException e) {
            receiver.onError(e);
            return;
        }
        receiver.onReceiveHardware(hardware);
    }

    @Override
    public void onError(Exception error) {
        if (Domoticz.isMissingResult(error))
            receiver.onReceiveHardware(new ArrayList<>());
        // the message of a reply which could not be read quotes it, passwords and all
        else if (error instanceof ParseError || error instanceof JSONException)
            receiver.onError(new JSONException("gethardware reply could not be read"));
        else
            receiver.onError(error);
    }
}
