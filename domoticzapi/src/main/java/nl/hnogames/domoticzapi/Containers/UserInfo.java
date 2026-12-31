
package nl.hnogames.domoticzapi.Containers;

import android.content.Context;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.Serializable;

import nl.hnogames.domoticzapi.R;

public class UserInfo implements Serializable {
    /**
     * The one of the version which still kept the password's hash, so that what it saved stays readable. The hash is as
     * good as the password at a login: it is not kept, and reading an old file skips it.
     */
    private static final long serialVersionUID = 5931051918652922512L;

    // private JSONObject jsonObject;
    private boolean Enabled = true;
    private int Rights;
    private String Username;
    private int idx;

    public UserInfo(String username, int rights) {
        Username = username;
        Rights = rights;
    }

    public UserInfo(JSONObject row) throws JSONException {
        // this.setJsonObject(row);
        if (row.has("Username"))
            setUsername(row.getString("Username"));
        if (row.has("idx"))
            setIdx(row.getInt("idx"));
        if (row.has("Rights"))
            setRights(row.getInt("Rights"));
        if (row.has("Enabled"))
            setEnabled(row.getBoolean("Enabled"));
    }

    @Override
    public String toString() {
        return "UserInfo{" +
                "idx=" + getIdx() +
                ", Username='" + getUsername() +
                ", Enabled=" + isEnabled() +
                "'}";
    }

    public boolean isEnabled() {
        return Enabled;
    }

    public void setEnabled(boolean enabled) {
        Enabled = enabled;
    }

    public int getRights() {
        return Rights;
    }

    public void setRights(int rights) {
        Rights = rights;
    }

    public String getRightsValue(Context context) {
        switch (Rights) {
            case 0:
                return context.getString(R.string.user_viewer);
            case 1:
                return context.getString(R.string.user_user);
            case 2:
                return context.getString(R.string.user_admin);
        }
        return "";
    }

    public String getUsername() {
        return Username;
    }

    public void setUsername(String username) {
        Username = username;
    }

    public int getIdx() {
        return idx;
    }

    public void setIdx(int idx) {
        this.idx = idx;
    }
}