
package nl.hnogames.domoticzapi.Containers;

import org.json.JSONException;
import org.json.JSONObject;

import nl.hnogames.domoticzapi.Utils.UsefulBits;

public class SwitchTimerInfo {

    JSONObject jsonObject;
    int Type = 0;
    String Date;
    String Time;
    String Active;
    int idx = 0;
    int Cmd = 0;
    int Days = 0;
    int MDay = 0;
    int Month = 0;
    int Occurence = 0;
    boolean Randomness = false;
    int Level = 0;
    String Color;
    boolean Persistent = false;
    boolean hasPersistent = false;

    public SwitchTimerInfo(JSONObject row) throws JSONException {
        this.jsonObject = row;

        if (row.has("Date") && !row.isNull("Date"))
            Date = row.optString("Date");
        if (row.has("Active") && !row.isNull("Active"))
            Active = row.optString("Active");
        if (row.has("Time") && !row.isNull("Time"))
            Time = row.optString("Time");
        Type = row.optInt("Type", 0);
        MDay = row.optInt("MDay", 0);
        Days = row.optInt("Days", 0);
        Cmd = row.optInt("Cmd", 0);
        Month = row.optInt("Month", 0);
        Occurence = row.optInt("Occurence", 0);
        Level = row.optInt("Level", 0);
        if (row.has("Color") && !row.isNull("Color"))
            Color = row.optString("Color");
        Randomness = optBool(row, "Randomness");
        if (row.has("Persistent") && !row.isNull("Persistent")) {
            hasPersistent = true;
            Persistent = optBool(row, "Persistent");
        }

        idx = row.getInt("idx");
    }

    private static boolean optBool(JSONObject row, String key) {
        Object o = row.opt(key);
        if (o instanceof Boolean)
            return (Boolean) o;
        return o != null && "true".equalsIgnoreCase(String.valueOf(o).trim());
    }

    public String getDate() {
        return Date;
    }

    public String getActive() {
        return Active;
    }

    public boolean isActive() {
        return Active != null && "true".equalsIgnoreCase(Active.trim());
    }

    public int getLevel() {
        return Level;
    }

    public String getColor() {
        return Color;
    }

    public boolean getPersistent() {
        return Persistent;
    }

    public boolean hasPersistent() {
        return hasPersistent;
    }

    public String getTime() {
        return Time;
    }

    public int getIdx() {
        return idx;
    }

    public int getType() {
        return Type;
    }

    public int getCmd() {
        return Cmd;
    }

    public int getMonthDay() {
        return MDay;
    }

    public int getDays() {
        return Days;
    }

    public int getMonth() {
        return Month;
    }

    public int getOccurence() {
        return Occurence;
    }

    public char[] getDaysBinary() {
        String binary = Integer.toBinaryString(Days);
        if (!UsefulBits.isEmpty(binary))
            return binary.toCharArray();
        else return null;
    }

    public boolean getRandomness() {
        return Randomness;
    }

}