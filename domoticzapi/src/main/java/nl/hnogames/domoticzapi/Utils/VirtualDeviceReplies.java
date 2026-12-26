package nl.hnogames.domoticzapi.Utils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;

import nl.hnogames.domoticzapi.Containers.HardwareInfo;

/** Reads the replies used for virtual devices. No error quotes the reply. */
public final class VirtualDeviceReplies {
    private VirtualDeviceReplies() {
    }

    /** Throws unless [reply] is an object with status OK. */
    public static JSONObject requireOk(String reply, String command) throws Exception {
        JSONObject json;
        try {
            json = new JSONObject(reply);
        } catch (JSONException | NullPointerException e) {
            throw new JSONException(command + " reply could not be read");
        }
        DomoticzStatusException error = DomoticzStatusException.check(json, command);
        if (error != null) throw error;
        if (!"OK".equalsIgnoreCase(json.optString("status")))
            throw new JSONException(command + " reply has no status OK");
        return json;
    }

    /** The idx of what [command] added; the server sends it as a text or a number. */
    public static int newIdx(String reply, String command) throws Exception {
        int idx = requireOk(reply, command).optInt("idx", 0);
        if (idx <= 0) throw new JSONException(command + " reply has no idx");
        return idx;
    }

    /** The hardware in the "result" of gethardware. A row without an idx is skipped. */
    public static ArrayList<HardwareInfo> hardware(String result) throws JSONException {
        ArrayList<HardwareInfo> hardware = new ArrayList<>();
        try {
            JSONArray rows = new JSONArray(result);
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.getJSONObject(i);
                int idx = row.optInt("idx", 0);
                if (idx > 0)
                    hardware.add(new HardwareInfo(idx, row.optString("Name", ""), row.optInt("Type", -1)));
            }
        } catch (JSONException e) {
            // its message can quote the reply
            throw new JSONException("gethardware reply could not be read");
        }
        return hardware;
    }
}
