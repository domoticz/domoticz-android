
package nl.hnogames.domoticzapi.Containers;

import com.google.gson.GsonBuilder;

import org.json.JSONException;
import org.json.JSONObject;

@SuppressWarnings("unused")
public class GraphPointInfo {

    private final JSONObject jsonObject;
    boolean hasTemperatureRange = false;
    boolean hasPercentageRange = false;
    private String dateTime;
    private String hu;
    private String ba;
    private float se = Float.NaN;
    private float te = Float.NaN;
    private float ta = Float.NaN;
    private float tm = Float.NaN;
    private String v;
    private String v1;
    private String v2;
    private String r1;
    private String r2;
    private String eg;//energie levering
    private String eu;//energie usage
    private String vMin;
    private String vMax;
    private String c;
    private String di;
    private String gu;
    private String sp;
    private String uvi;
    private String mm;
    private String u;
    private String co2_min;
    private String co2_max;
    private String co2;
    private String co2_avg;

    private String lux;
    private String lux_min;
    private String lux_max;
    private String lux_avg;

    public GraphPointInfo(JSONObject row) throws JSONException {
        this.jsonObject = row;

        if (row.has("te"))
            te = (float) row.optDouble("te");
        if (row.has("ta")) {
            ta = (float) row.optDouble("ta");
            if (row.has("tm"))
                tm = (float) row.optDouble("tm");
        } else
            hasTemperatureRange = false;
        if (row.has("se"))
            se = (float) row.optDouble("se");
        if (row.has("d"))
            dateTime = row.getString("d");
        if (row.has("v"))
            v = row.getString("v");
        else if (row.has("v_avg")) {
            hasPercentageRange = true;
            v = row.getString("v_avg");
            vMin = row.getString("v_min");
            vMax = row.getString("v_max");
        }

        if (row.has("lux"))
            lux = row.getString("lux");
        if (row.has("lux_min"))
            lux_min = row.getString("lux_min");
        if (row.has("lux_max"))
            lux_max = row.getString("lux_max");
        if (row.has("lux_avg"))
            lux_avg = row.getString("lux_avg");

        if (row.has("v1"))
            v1 = row.getString("v1");
        if (row.has("v2"))
            v2 = row.getString("v2");
        if (row.has("r1"))
            r1 = row.getString("r1");
        if (row.has("r2"))
            r2 = row.getString("r2");
        if (row.has("eg"))
            eg = row.getString("eg");
        if (row.has("eu"))
            eu = row.getString("eu");
        if (row.has("c"))
            c = row.getString("c");
        if (row.has("hu"))
            hu = row.getString("hu");
        if (row.has("ba"))
            ba = row.getString("ba");
        if (row.has("sp"))
            sp = row.getString("sp");
        if (row.has("di"))
            di = row.getString("di");
        if (row.has("gu"))
            gu = row.getString("gu");
        if (row.has("uvi"))
            uvi = row.getString("uvi");
        if (row.has("u"))
            u = row.getString("u");
        else if (row.has("u_max"))
            u = row.getString("u_max");
        if (row.has("mm"))
            mm = row.getString("mm");

        if (row.has("co2"))
            co2 = row.getString("co2");
        if (row.has("co2_max"))
            co2_max = row.getString("co2_max");
        if (row.has("co2_min"))
            co2_min = row.getString("co2_min");
        if (row.has("co2_avg"))
            co2_avg = row.getString("co2_avg");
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

    public String getLux() {
        return lux;
    }

    public String getLuxMin() {
        return lux_min;
    }

    public String getLuxMax() {
        return lux_max;
    }

    public String getLuxAvg() {
        return lux_avg;
    }

    public String getValue() {
        return v;
    }

    /** The first tariff of a P1 row of the longer ranges ("v1"); its "v" is absent there. */
    public String getFirstValue() {
        return v1;
    }

    public String getSecondValue() {
        return v2;
    }

    public String getPowerReturn() {
        return r1;
    }

    public String getSecondPowerReturn() {
        return r2;
    }

    public String getPowerUsage() {
        return eu;
    }

    public String getPowerDelivery() {
        return eg;
    }

    public String getValueMin() {
        return vMin;
    }

    public String getValueMax() {
        return vMax;
    }

    public boolean hasValueRange() {
        return hasPercentageRange;
    }

    public float getTemperature() {
        if (!hasTemperatureRange)
            return te;
        else
            return ta;
    }

    public float getTemperatureMin() {
        return tm;
    }

    public float getTemperatureMax() {
        return te;
    }

    public boolean hasTemperatureRange() {
        return hasTemperatureRange;
    }

    public float getSetPoint() {
        return se;
    }

    public String getHumidity() {
        return hu;
    }

    public String getSunPower() {
        return uvi;
    }

    public String getCounter() {
        return c;
    }

    public String getSpeed() {
        return sp;
    }

    public String getDirection() {
        return di;
    }

    public String getRain() {
        return mm;
    }

    public String getUsage() {
        return u;
    }

    public String getBarometer() {
        return ba;
    }

    public String getDateTime() {
        return dateTime;
    }

    public String getCo2() {
        return co2;
    }

    /** The average of an air-quality row of the longer ranges ("co2_avg"); its "co2" is absent there. */
    public String getCo2Avg() {
        return co2_avg;
    }

    public String getCo2Max() {
        return co2_max;
    }

    public String getCo2Min() {
        return co2_min;
    }

    public JSONObject getJsonObject() {
        return this.jsonObject;
    }

}