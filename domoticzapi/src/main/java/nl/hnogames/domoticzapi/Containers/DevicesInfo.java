
package nl.hnogames.domoticzapi.Containers;

import android.text.Html;

import androidx.annotation.NonNull;

import com.google.gson.GsonBuilder;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.Serializable;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;

import nl.hnogames.domoticzapi.DomoticzValues;
import nl.hnogames.domoticzapi.Utils.SwitchStateText;
import nl.hnogames.domoticzapi.Utils.UsefulBits;

public class DevicesInfo implements Comparable, Serializable {

    @SuppressWarnings("unused")
    private final String TAG = DevicesInfo.class.getSimpleName();

    @SuppressWarnings("FieldCanBeLocal")
    private final String UNKNOWN = "Unknown";
    private String jsonObject;
    private boolean timers;
    private int idx;
    private String Name;
    private String Description;
    private String LastUpdate;
    private double temp;
    private double setPoint;
    private String Type;
    private String SubType;
    private int Favorite;
    private int HardwareID;
    private String HardwareName;
    private String TypeImg;
    private String PlanID;
    private String Modes;
    private int Mode;
    private int batteryLevel;
    private int maxDimLevel;
    private int signalLevel;
    private boolean useCustomImage;
    private String status;
    private int level;
    private int switchTypeVal;
    private String switchType;
    private String CounterToday;
    private String Counter;
    private String CounterDelivToday;
    private String CounterDeliv;
    private String LevelNames;
    private String Usage;
    private String UsageDeliv;
    private String Image;
    private String Data;
    private String Timers;

    private String Rain;
    private String RainRate;
    private String ForecastStr;
    private String HumidityStatus;
    private String DirectionStr;
    private String Direction;
    private String Chill;
    private String Speed;

    private double DewPoint = Double.NaN;
    private long Temp;
    private int Barometer;

    private int CameraIdx;
    private boolean UsedByCamera;

    private boolean Notifications;
    private boolean statusBoolean;
    private boolean isProtected;
    private boolean isLevelOffHidden;

    private boolean ReverseState;
    private boolean ReversePosition;

    private double Step;
    private boolean hasStep;
    private double Max;
    private boolean hasMax;
    private double Min;
    private String vunit;
    private boolean hasMin;

    public DevicesInfo(JSONObject row) throws JSONException {
        this.jsonObject = row.toString();
        try {
            if (row.has("LevelInt"))
                level = row.getInt("LevelInt");
        } catch (Exception e) {
            level = 0;
        }
        if (row.has("Rain"))
            Rain = row.getString("Rain");
        if (row.has("RainRate"))
            RainRate = row.getString("RainRate");
        if (row.has("ForecastStr"))
            ForecastStr = row.getString("ForecastStr");
        if (row.has("HumidityStatus"))
            HumidityStatus = row.getString("HumidityStatus");
        if (row.has("Direction"))
            Direction = row.getString("Direction");
        if (row.has("DirectionStr"))
            DirectionStr = row.getString("DirectionStr");
        if (row.has("Chill"))
            Chill = row.getString("Chill");
        if (row.has("Speed"))
            Speed = row.getString("Speed");
        if (row.has("Modes")) {
            Modes = row.getString("Modes");
            if (UsefulBits.isBase64Encoded(Modes))
                Modes = UsefulBits.decodeBase64(Modes);
        }
        if (row.has("Mode")) {
            try {
                Mode = row.getInt("Mode");
            } catch (Exception ex) {
                Mode = 0;
            }
        }
        // NaN when the device has no dew point: 0 and negative values are real readings
        try {
            DewPoint = row.has("DewPoint") ? row.getDouble("DewPoint") : Double.NaN;
        } catch (Exception ex) {
            DewPoint = Double.NaN;
        }
        if (row.has("Temp")) {
            try {
                Temp = row.getLong("Temp");
            } catch (Exception ex) {
                Temp = 0;
            }
        }
        if (row.has("Barometer")) {
            try {
                Barometer = row.getInt("Barometer");
            } catch (Exception ex) {
                Barometer = 0;
            }
        }

        if (row.has("Description"))
            Description = row.getString("Description");

        try {
            if (row.has("MaxDimLevel"))
                maxDimLevel = row.getInt("MaxDimLevel");
        } catch (Exception e) {
            maxDimLevel = 1;
        }

        try {
            if (row.has("CustomImage"))
                useCustomImage = row.getInt("CustomImage") > 0;
            else
                useCustomImage = false;
        } catch (Exception ignored) {
            useCustomImage = false;
        }

        if (row.has("Counter"))
            Counter = row.getString("Counter");
        if (row.has("Image"))
            Image = row.getString("Image");
        if (row.has("LevelNames")) {
            LevelNames = row.getString("LevelNames");
            if (UsefulBits.isBase64Encoded(LevelNames))
                LevelNames = UsefulBits.decodeBase64(LevelNames);
        }

        if (row.has("CounterToday"))
            CounterToday = row.getString("CounterToday");
        if (row.has("CounterDeliv"))
            CounterDeliv = row.getString("CounterDeliv");
        if (row.has("CounterDelivToday"))
            CounterDelivToday = row.getString("CounterDelivToday");

        if (row.has("Usage"))
            Usage = row.getString("Usage");
        if (row.has("UsageDeliv"))
            UsageDeliv = row.getString("UsageDeliv");

        try {
            if (row.has("Status"))
                status = row.getString("Status");
        } catch (Exception e) {
            status = "";
        }
        try {
            if (row.has("Timers"))
                Timers = row.getString("Timers");
        } catch (Exception e) {
            Timers = "False";
        }
        try {
            if (row.has("Data"))
                Data = row.getString("Data");
        } catch (Exception e) {
            status = "";
        }
        try {
            if (row.has("PlanID"))
                PlanID = row.getString("PlanID");
        } catch (Exception e) {
            PlanID = "";
        }
        try {
            if (row.has("BatteryLevel"))
                batteryLevel = row.getInt("BatteryLevel");
        } catch (Exception e) {
            batteryLevel = 0;
        }
        try {
            isProtected = row.getBoolean("Protected");
        } catch (Exception e) {
            isProtected = false;
        }
        try {
            isLevelOffHidden = row.getBoolean("LevelOffHidden");
        } catch (Exception e) {
            isLevelOffHidden = false;
        }
        try {
            ReversePosition = row.getBoolean("ReversePosition");
        } catch (Exception e) {
            ReversePosition = false;
        }
        try {
            ReverseState = row.getBoolean("ReverseState");
        } catch (Exception e) {
            ReverseState = false;
        }
        try {
            if (row.has("SignalLevel"))
                signalLevel = row.getInt("SignalLevel");
        } catch (Exception e) {
            signalLevel = 0;
        }
        try {
            if (row.has("SwitchType"))
                switchType = row.getString("SwitchType");
        } catch (Exception e) {
            switchType = UNKNOWN;
        }
        try {
            if (row.has("SwitchTypeVal"))
                switchTypeVal = row.getInt("SwitchTypeVal");
        } catch (Exception e) {
            switchTypeVal = 999999;
        }

        if (row.has("Favorite"))
            Favorite = row.getInt("Favorite");
        if (row.has("HardwareID"))
            HardwareID = row.getInt("HardwareID");
        if (row.has("HardwareName"))
            HardwareName = row.getString("HardwareName");
        if (row.has("LastUpdate"))
            LastUpdate = row.getString("LastUpdate");
        if (row.has("Name"))
            Name = row.getString("Name");
        if (row.has("TypeImg"))
            TypeImg = row.getString("TypeImg");
        if (row.has("Type"))
            Type = row.getString("Type");
        if (row.has("SubType"))
            SubType = row.getString("SubType");
        if (row.has("Timers"))
            timers = row.getBoolean("Timers");
        if (row.has("Notifications"))
            Notifications = row.getBoolean("Notifications");

        idx = row.getInt("idx");

        try {
            signalLevel = row.getInt("SignalLevel");
        } catch (Exception ex) {
            signalLevel = 0;
        }

        try {
            if (row.has("Temp")) {
                temp = row.getDouble("Temp");
            } else {
                temp = Double.NaN;
            }
        } catch (Exception ex) {
            temp = Double.NaN;
        }

        try {
            if (row.has("CameraIdx"))
                CameraIdx = row.getInt("CameraIdx");
        } catch (Exception e) {
            CameraIdx = -1;
        }
        try {
            UsedByCamera = row.getBoolean("UsedByCamera");
        } catch (Exception e) {
            UsedByCamera = false;
        }

        try {
            if (row.has("SetPoint")) {
                setPoint = row.getDouble("SetPoint");
            } else {
                setPoint = Double.NaN;
            }
        } catch (Exception ex) {
            setPoint = Double.NaN;
        }

        if (row.has("step")) {
            hasStep = true;
            try {
                Step = row.getDouble("step");
            } catch (Exception ignored) {
                Step = 0;
            }
        } else {
            hasStep = false;
        }

        if (row.has("max")) {
            hasMax = true;
            try {
                Max = row.getDouble("max");
            } catch (Exception ignored) {
                Max = 0;
            }
        } else {
            hasMax = false;
        }

        if (row.has("min")) {
            hasMin = true;
            try {
                Min = row.getDouble("min");
            } catch (Exception ignored) {
                Min = 0;
            }
        } else {
            hasMin = false;
        }
        if (row.has("vunit"))
            vunit = row.getString("vunit");
    }

    public DevicesInfo() {
    }

    public boolean getFavoriteBoolean() {
        boolean favorite = this.Favorite == 1;
        return favorite;
    }

    public void setFavoriteBoolean(boolean favorite) {
        if (favorite) this.Favorite = 1;
        else this.Favorite = 0;
    }

    public String getVUnit() {
        return vunit;
    }

    public String getCounterDeliv() {
        return CounterDeliv;
    }

    public String getCounterDelivToday() {
        return CounterDelivToday;
    }

    public double getTemperature() {
        return temp;
    }

    public double getSetPoint() {
        return setPoint;
    }

    public void setSetPoint(double setPoint) {
        this.setPoint = setPoint;
    }

    public String getCounter() {
        return Counter;
    }

    public String getUsage() {
        return Usage;
    }

    public String getUsageDeliv() {
        return UsageDeliv;
    }

    public String getTimers() {
        return Timers;
    }

    public String getSubType() {
        return SubType;
    }

    public String getPlanID() {
        return PlanID;
    }

    /**
     * The rooms (plans) this device sits in, from the "PlanIDs" array of its row: ids above 0, each once. Empty when
     * the row has none.
     */
    public List<Integer> getPlanIds() {
        LinkedHashSet<Integer> ids = new LinkedHashSet<>();
        if (jsonObject != null) {
            try {
                JSONArray array = new JSONObject(jsonObject).optJSONArray("PlanIDs");
                for (int i = 0; array != null && i < array.length(); i++) {
                    int id = array.optInt(i);
                    if (id > 0) ids.add(id);
                }
            } catch (JSONException e) {
                return new ArrayList<>();
            }
        }
        return new ArrayList<>(ids);
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    /** Whether the app wrote a status ahead of the server which the server words differently. */
    private transient boolean statusImitated;

    public boolean isStatusImitated() {
        return statusImitated;
    }

    public void setStatusImitated(boolean statusImitated) {
        this.statusImitated = statusImitated;
    }

    public double getStep() {
        return Step;
    }

    public void setStep(double step) {
        this.Step = step;
    }

    public boolean hasStep() {
        return hasStep;
    }

    public double getMax() {
        return Max;
    }

    public void setMax(double Max) {
        this.Max = Max;
    }

    public boolean hasMax() {
        return hasMax;
    }

    public double getMin() {
        return Min;
    }

    public void setMin(double Min) {
        this.Min = Min;
    }

    public boolean hasMin() {
        return hasMin;
    }

    public ArrayList<String> getLevelNames() {
        if (UsefulBits.isEmpty(LevelNames))
            return null;
        String[] names = Pattern.compile("|", Pattern.LITERAL).split(LevelNames);

        ArrayList<String> newNames = new ArrayList<String>();
        for (int i = 0; i < names.length; i++) {
            newNames.add(Html.fromHtml(names[i]).toString());
        }
        return newNames;
    }

    public boolean getStatusBoolean() {
        try {
            boolean statusBoolean = true;
            if (status.equalsIgnoreCase(DomoticzValues.Device.Blind.State.OFF) || status.equalsIgnoreCase(DomoticzValues.Device.Blind.State.CLOSED))
                statusBoolean = false;
            else if ((status.equalsIgnoreCase(DomoticzValues.Device.Door.State.UNLOCKED) && switchTypeVal == DomoticzValues.Device.Type.Value.DOORLOCK) ||
                    (status.equalsIgnoreCase(DomoticzValues.Device.Door.State.UNLOCKED) && switchTypeVal == DomoticzValues.Device.Type.Value.DOORLOCKINVERTED))
                statusBoolean = false;
            this.statusBoolean = statusBoolean;
            return statusBoolean;
        } catch (Exception ex) {
            this.statusBoolean = false;
            return false;
        }
    }

    private boolean isSceneType() {
        return DomoticzValues.Scene.Type.GROUP.equals(Type) || DomoticzValues.Scene.Type.SCENE.equals(Type);
    }

    public void setStatusBoolean(boolean status) {
        this.statusBoolean = status;
        if (!isSceneType())
            setStatus(SwitchStateText.forState(switchTypeVal, status));
        else
            setStatus(status ? DomoticzValues.Device.Blind.State.ON : DomoticzValues.Device.Blind.State.OFF);
    }

    /**
     * Switch position as the server reports it after an on/off command: the boolean, Status and Data together.
     * The device cards show Data, so setting only the boolean (or Status) leaves the old text. Data is left alone
     * for scenes and groups.
     */
    public void setSwitchedOn(boolean on) {
        setStatusBoolean(on);
        if (!isSceneType())
            this.Data = SwitchStateText.forState(switchTypeVal, on);
    }

    @Override
    public String toString() {
        return this.getClass().getSimpleName() + "{" +
                new GsonBuilder()
                        .serializeSpecialFloatingPointValues()
                        .create()
                        .toJson(this) +
                '}';
    }

    public int getCameraIdx() {
        return CameraIdx;
    }

    public boolean getUsedByCamera() {
        return UsedByCamera;
    }

    public int getIdx() {
        return idx;
    }

    public void setIdx(int idx) {
        this.idx = idx;
    }

    public String getName() {
        return Name;
    }

    public void setName(String name) {
        Name = name;
    }

    public String getDescription() {
        return Description;
    }

    public void setDescription(String description) {
        Description = description;
    }

    public boolean getUseCustomImage() {
        return useCustomImage;
    }

    public int getFavorite() {
        return Favorite;
    }

    public void setFavorite(int favorite) {
        Favorite = favorite;
    }

    public int getHardwareID() {
        return HardwareID;
    }

    public void setHardwareID(int hardwareID) {
        HardwareID = hardwareID;
    }

    public String getHardwareName() {
        return HardwareName;
    }

    public String getCounterToday() {
        return CounterToday;
    }

    public String getImage() {
        return Image;
    }

    public String getTypeImg() {
        return TypeImg;
    }

    public void setTypeImg(String typeImg) {
        TypeImg = typeImg;
    }

    public String getType() {
        return Type;
    }

    public void setType(String type) {
        Type = type;
    }

    /**
     * Security panel state from the status text: Domoticz reports "Normal" when disarmed and
     * "Arm Home" / "Arm Away" when armed (the same check the security rows use for the arm/disarm button).
     */
    public boolean isSecurityArmed() {
        return isSecurityArmed(Data);
    }

    public static boolean isSecurityArmed(String securityData) {
        return securityData != null && securityData.trim().toLowerCase(java.util.Locale.ROOT).startsWith("arm");
    }

    public String getData() {
        return Data;
    }

    public void setData(String data) {
        this.Data = data;
    }

    public boolean isSceneOrGroup() {
        return getType().equals(DomoticzValues.Scene.Type.GROUP) || getType().equals(DomoticzValues.Scene.Type.SCENE);
    }

    public String getLastUpdate() {
        return LastUpdate;
    }

    public void setLastUpdate(String lastUpdate) {
        LastUpdate = lastUpdate;
    }

    public Date getLastUpdateDateTime() {
        //Time format: 2016-01-30 12:48:37
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        try {
            return format.parse(LastUpdate);
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    public int getModeId() {
        return Mode;
    }

    public void setModeId(int mode) {
        Mode = mode;
    }

    public void SetModeId(int mode) {
        this.Mode = mode;
    }

    public ArrayList<String> getModes() {
        if (UsefulBits.isEmpty(Modes))
            return null;
        String[] names = Pattern.compile(";", Pattern.LITERAL).split(Modes);

        ArrayList<String> newNames = new ArrayList<String>();
        for (String value : names) {
            try {
                Integer.parseInt(value);
            } catch (NumberFormatException e) {
                newNames.add(Html.fromHtml(value).toString());
            }
        }

        return newNames;
    }

    public String getJsonObject() {
        return this.jsonObject;
    }

    public boolean isProtected() {
        return isProtected;
    }

    public boolean isLevelOffHidden() {
        return isLevelOffHidden;
    }

    public boolean ReversePosition() {
        return ReversePosition;
    }

    public boolean ReverseState() {
        return ReverseState;
    }

    public void setIsProtected(boolean isProtected) {
        this.isProtected = isProtected;
    }

    public int getMaxDimLevel() {
        return maxDimLevel;
    }

    public int getLevel() {
        return level;
    }

    public void setLevel(int level) {
        this.level = level;
    }

    public int getBatteryLevel() {
        return batteryLevel;
    }

    public int getSignalLevel() {
        return signalLevel;
    }

    public int getSwitchTypeVal() {
        return switchTypeVal;
    }

    public String getSwitchType() {
        return switchType;
    }

    @Override
    public int compareTo(@NonNull Object another) {
        return this.getName().compareTo(((DevicesInfo) another).getName());
    }

    public boolean hasNotifications() {
        return Notifications;
    }

    public String getForecastStr() {
        return ForecastStr;
    }

    public String getHumidityStatus() {
        return HumidityStatus;
    }

    public String getDirectionStr() {
        return DirectionStr;
    }

    public String getDirection() {
        return Direction;
    }

    public String getChill() {
        return Chill;
    }

    public String getSpeed() {
        return Speed;
    }

    public int getBarometer() {
        return Barometer;
    }

    public double getDewPoint() {
        return DewPoint;
    }

    public long getTemp() {
        return Temp;
    }

    public String getRain() {
        return Rain;
    }

    public String getRainRate() {
        return RainRate;
    }

    public void setNotifications(boolean notifications) {
        Notifications = notifications;
    }
}