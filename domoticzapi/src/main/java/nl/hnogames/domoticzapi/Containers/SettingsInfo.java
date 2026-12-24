
package nl.hnogames.domoticzapi.Containers;

import org.json.JSONException;
import org.json.JSONObject;

public class SettingsInfo {
    private final JSONObject jsonObject;
    private String secPassword;
    private int secOnDelay;

    public SettingsInfo(JSONObject row) throws JSONException {
        this.jsonObject = row;
        if (row.has("SecPassword"))
            secPassword = row.getString("SecPassword");
        if (row.has("SecOnDelay"))
            secOnDelay = row.getInt("SecOnDelay");
    }

    @Override
    public String toString() {
        // not the reply or the security password: this text ends up in logcat
        return "SettingsInfo{secOnDelay=" + secOnDelay + '}';
    }

    public String getSecPassword() {
        return secPassword;
    }

    public int getSecOnDelay() {
        return secOnDelay;
    }

}