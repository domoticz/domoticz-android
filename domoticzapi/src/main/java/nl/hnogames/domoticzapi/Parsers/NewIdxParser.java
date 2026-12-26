package nl.hnogames.domoticzapi.Parsers;

import nl.hnogames.domoticzapi.Interfaces.JSONParserInterface;
import nl.hnogames.domoticzapi.Interfaces.NewIdxReceiver;
import nl.hnogames.domoticzapi.Utils.VirtualDeviceReplies;

public class NewIdxParser implements JSONParserInterface {
    private final NewIdxReceiver receiver;
    private final String command;

    public NewIdxParser(NewIdxReceiver receiver, String command) {
        this.receiver = receiver;
        this.command = command;
    }

    @Override
    public void parseResult(String result) {
        int idx;
        try {
            idx = VirtualDeviceReplies.newIdx(result, command);
        } catch (Exception e) {
            receiver.onError(e);
            return;
        }
        receiver.onReceiveIdx(idx);
    }

    @Override
    public void onError(Exception error) {
        receiver.onError(error);
    }
}
