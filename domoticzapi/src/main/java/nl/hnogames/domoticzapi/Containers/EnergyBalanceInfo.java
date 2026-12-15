package nl.hnogames.domoticzapi.Containers;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Result of the getenergybalance command. Totals are kWh; null means the value was absent.
 */
public class EnergyBalanceInfo implements Serializable {
    private static final Pattern DAY = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    public String day;
    public String oldestDay;
    public String method;
    public Integer intervals;

    public Double importKwh;
    public Double export;
    public Double house;
    public Double solar;
    public Double solarToHouse;
    public Double solarToGrid;
    public Double solarToBattery;
    public Double gridToHouse;
    public Double gridToBattery;
    public Double batteryIn;
    public Double batteryOut;
    public Double batteryToHouse;
    public Double batteryToGrid;
    public Double selfSufficiency;

    public List<EnergyBalancePoint> series = new ArrayList<>();

    /** Fields are at the top level of the reply (not under "result"). */
    public static EnergyBalanceInfo parse(JSONObject o) {
        EnergyBalanceInfo i = new EnergyBalanceInfo();
        if (o == null)
            return i;
        i.day = str(o, "Day");
        i.oldestDay = str(o, "OldestDay");
        i.method = str(o, "Method");
        Double n = num(o.opt("Intervals"));
        i.intervals = n != null && n >= 1 && n <= Integer.MAX_VALUE ? Integer.valueOf(n.intValue()) : null;

        i.importKwh = num(o.opt("Import"));
        i.export = num(o.opt("Export"));
        i.house = num(o.opt("House"));
        i.solar = num(o.opt("Solar"));
        i.solarToHouse = num(o.opt("SolarToHouse"));
        i.solarToGrid = num(o.opt("SolarToGrid"));
        i.solarToBattery = num(o.opt("SolarToBattery"));
        i.gridToHouse = num(o.opt("GridToHouse"));
        i.gridToBattery = num(o.opt("GridToBattery"));
        i.batteryIn = num(o.opt("BatteryIn"));
        i.batteryOut = num(o.opt("BatteryOut"));
        i.batteryToHouse = num(o.opt("BatteryToHouse"));
        i.batteryToGrid = num(o.opt("BatteryToGrid"));
        i.selfSufficiency = num(o.opt("SelfSufficiency"));

        JSONArray a = o.optJSONArray("Series");
        if (a != null) {
            for (int k = 0; k < a.length(); k++) {
                JSONObject p = a.optJSONObject(k);
                if (p == null)
                    continue;
                i.series.add(new EnergyBalancePoint(
                        str(p, "d"),
                        intOf(p.opt("g")),
                        intOf(p.opt("s")),
                        intOf(p.opt("bg")),
                        intOf(p.opt("bs"))));
            }
        }
        return i;
    }

    /** Query suffix: "&series=1" when series, "&day=YYYY-MM-DD" only for a valid day. */
    public static String query(String day, boolean series) {
        StringBuilder sb = new StringBuilder();
        if (series)
            sb.append("&series=1");
        if (day != null && DAY.matcher(day).matches())
            sb.append("&day=").append(day);
        return sb.toString();
    }

    private static String str(JSONObject o, String key) {
        Object v = o.opt(key);
        if (v == null || v == JSONObject.NULL)
            return null;
        return String.valueOf(v);
    }

    private static int intOf(Object v) {
        Double d = num(v);
        return d == null ? 0 : (int) Math.round(d);
    }

    private static Double num(Object v) {
        if (v instanceof Number)
            return ((Number) v).doubleValue();
        if (v instanceof String) {
            try {
                return Double.valueOf(((String) v).trim());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }
}
