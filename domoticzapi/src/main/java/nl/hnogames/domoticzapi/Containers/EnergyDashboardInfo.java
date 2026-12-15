package nl.hnogames.domoticzapi.Containers;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Container for Energy Dashboard configuration
 * Represents the energy dashboard device IDs and settings from Domoticz
 */
public class EnergyDashboardInfo implements Serializable {

    public static final int NO_DEVICE = -1;

    private boolean convertWaterM3ToLiter;
    private boolean degreeDaysWeighted;
    private boolean displayFlowWithLines;
    private boolean displayOutsideTemp;
    private boolean displayTime;
    private boolean useCustomIcons;

    private String extra1Field;
    private String extra1Icon;
    private String extra2Field;
    private String extra2Icon;
    private String extra3Field;
    private String extra3Icon;

    private int idBatterySoc = NO_DEVICE;
    private int idBatteryWatt = NO_DEVICE;
    private int idBatteryVolt = NO_DEVICE;
    private int idBatteryEnergyIn = NO_DEVICE;
    private int idBatteryEnergyOut = NO_DEVICE;
    private int idExtra1 = NO_DEVICE;
    private int idExtra2 = NO_DEVICE;
    private int idExtra3 = NO_DEVICE;
    private int idGas = NO_DEVICE;
    private int idOutsideTempSensor = NO_DEVICE;
    private int idP1 = NO_DEVICE;
    private int idSolar = NO_DEVICE;
    private int idTextSensor = NO_DEVICE;
    private int idWater = NO_DEVICE;
    private int[] idAirco = new int[0];

    public EnergyDashboardInfo() {
    }

    public EnergyDashboardInfo(JSONObject row) throws JSONException {
        mapFields(row);
    }

    public EnergyDashboardInfo(String json) {
        try {
            mapFields(new JSONObject(json));
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }

    /**
     * Tolerant parse. Accepts {result:{ESettings:{..}}}, {ESettings:{..}} or the ESettings object itself.
     */
    public static EnergyDashboardInfo parse(JSONObject root) {
        EnergyDashboardInfo info = new EnergyDashboardInfo();
        if (root != null)
            info.mapFields(root);
        return info;
    }

    private void mapFields(JSONObject root) {
        JSONObject s = root;
        JSONObject result = root.optJSONObject("result");
        if (result != null)
            s = result;
        JSONObject es = s.optJSONObject("ESettings");
        if (es != null)
            s = es;
        else if (s != root || root.has("ESettings"))
            return; // wrapper present but no settings

        convertWaterM3ToLiter = optBool(s, "ConvertWaterM3ToLiter");
        degreeDaysWeighted = optBool(s, "DegreeDaysWeighted");
        displayFlowWithLines = optBool(s, "DisplayFlowWithLines");
        displayOutsideTemp = optBool(s, "DisplayOutsideTemp");
        displayTime = optBool(s, "DisplayTime");
        useCustomIcons = optBool(s, "UseCustomIcons");

        extra1Field = optStr(s, "Extra1Field");
        extra1Icon = optStr(s, "Extra1Icon");
        extra2Field = optStr(s, "Extra2Field");
        extra2Icon = optStr(s, "Extra2Icon");
        extra3Field = optStr(s, "Extra3Field");
        extra3Icon = optStr(s, "Extra3Icon");

        idP1 = optId(s, "idP1");
        idSolar = optId(s, "idSolar");
        idBatteryWatt = optId(s, "idBatteryWatt");
        idBatterySoc = optId(s, "idBatterySoc");
        idBatteryVolt = optId(s, "idBatteryVolt");
        idBatteryEnergyIn = optId(s, "idBatteryEnergyIn");
        idBatteryEnergyOut = optId(s, "idBatteryEnergyOut");
        idGas = optId(s, "idGas");
        idWater = optId(s, "idWater");
        idOutsideTempSensor = optId(s, "idOutsideTempSensor");
        idTextSensor = optId(s, "idTextSensor");
        idExtra1 = optId(s, "idExtra1");
        idExtra2 = optId(s, "idExtra2");
        idExtra3 = optId(s, "idExtra3");
        idAirco = optIdArray(s, "idAirco");
    }

    static int toId(Object o) {
        int v = NO_DEVICE;
        if (o instanceof Number) {
            long l = ((Number) o).longValue();
            v = l >= 1 && l <= Integer.MAX_VALUE ? (int) l : NO_DEVICE;
        } else if (o instanceof String) {
            try {
                v = Integer.parseInt(((String) o).trim());
            } catch (NumberFormatException e) {
                v = NO_DEVICE;
            }
        }
        return v > 0 ? v : NO_DEVICE;
    }

    static int optId(JSONObject o, String key) {
        return toId(o.opt(key));
    }

    static int[] optIdArray(JSONObject o, String key) {
        Object v = o.opt(key);
        List<Integer> out = new ArrayList<>();
        if (v instanceof JSONArray) {
            JSONArray a = (JSONArray) v;
            for (int i = 0; i < a.length(); i++) {
                int id = toId(a.opt(i));
                if (id != NO_DEVICE)
                    out.add(id);
            }
        } else {
            int id = toId(v);
            if (id != NO_DEVICE)
                out.add(id);
        }
        int[] r = new int[out.size()];
        for (int i = 0; i < r.length; i++)
            r[i] = out.get(i);
        return r;
    }

    static boolean optBool(JSONObject o, String key) {
        Object v = o.opt(key);
        if (v instanceof Boolean)
            return (Boolean) v;
        if (v instanceof Number)
            return ((Number) v).doubleValue() != 0;
        if (v instanceof String) {
            String t = ((String) v).trim();
            return t.equalsIgnoreCase("true") || t.equals("1");
        }
        return false;
    }

    static String optStr(JSONObject o, String key) {
        Object v = o.opt(key);
        if (v == null || v == JSONObject.NULL)
            return null;
        return String.valueOf(v);
    }

    /** Configured device ids (all kinds), deduplicated, in declaration order. */
    public List<Integer> configuredDeviceIds() {
        Set<Integer> ids = new LinkedHashSet<>();
        int[] singles = {idP1, idSolar, idBatteryWatt, idBatterySoc, idBatteryVolt,
                idBatteryEnergyIn, idBatteryEnergyOut, idGas, idWater, idOutsideTempSensor,
                idTextSensor, idExtra1, idExtra2, idExtra3};
        for (int id : singles)
            if (id > 0)
                ids.add(id);
        for (int id : idAirco)
            if (id > 0)
                ids.add(id);
        return new ArrayList<>(ids);
    }

    public boolean hasAnyDevice() {
        return !configuredDeviceIds().isEmpty();
    }

    // Getters for boolean fields
    public boolean isConvertWaterM3ToLiter() {
        return convertWaterM3ToLiter;
    }

    public boolean isDegreeDaysWeighted() {
        return degreeDaysWeighted;
    }

    public boolean isDisplayFlowWithLines() {
        return displayFlowWithLines;
    }

    public boolean isDisplayOutsideTemp() {
        return displayOutsideTemp;
    }

    public boolean isDisplayTime() {
        return displayTime;
    }

    public boolean isUseCustomIcons() {
        return useCustomIcons;
    }

    // Getters for string fields
    public String getExtra1Field() {
        return extra1Field;
    }

    public String getExtra1Icon() {
        return extra1Icon;
    }

    public String getExtra2Field() {
        return extra2Field;
    }

    public String getExtra2Icon() {
        return extra2Icon;
    }

    public String getExtra3Field() {
        return extra3Field;
    }

    public String getExtra3Icon() {
        return extra3Icon;
    }

    // Getters for integer fields (device IDs)
    public int getIdBatterySoc() {
        return idBatterySoc;
    }

    public int getIdBatteryWatt() {
        return idBatteryWatt;
    }

    public int getIdBatteryVolt() {
        return idBatteryVolt;
    }

    public int getIdBatteryEnergyIn() {
        return idBatteryEnergyIn;
    }

    public int getIdBatteryEnergyOut() {
        return idBatteryEnergyOut;
    }

    public int[] getIdAirco() {
        return idAirco;
    }

    public int getIdExtra1() {
        return idExtra1;
    }

    public int getIdExtra2() {
        return idExtra2;
    }

    public int getIdExtra3() {
        return idExtra3;
    }

    public int getIdGas() {
        return idGas;
    }

    public int getIdOutsideTempSensor() {
        return idOutsideTempSensor;
    }

    public int getIdP1() {
        return idP1;
    }

    public int getIdSolar() {
        return idSolar;
    }

    public int getIdTextSensor() {
        return idTextSensor;
    }

    public int getIdWater() {
        return idWater;
    }

    @Override
    public String toString() {
        return "EnergyDashboardInfo{" +
                "idP1=" + idP1 +
                ", idSolar=" + idSolar +
                ", idBatteryWatt=" + idBatteryWatt +
                ", idBatterySoc=" + idBatterySoc +
                ", idGas=" + idGas +
                ", idWater=" + idWater +
                ", idOutsideTempSensor=" + idOutsideTempSensor +
                ", displayTime=" + displayTime +
                ", displayOutsideTemp=" + displayOutsideTemp +
                '}';
    }
}
