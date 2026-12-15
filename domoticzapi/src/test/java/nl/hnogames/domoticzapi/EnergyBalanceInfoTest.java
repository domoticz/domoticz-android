package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import nl.hnogames.domoticzapi.Containers.EnergyBalanceInfo;
import nl.hnogames.domoticzapi.Containers.EnergyBalancePoint;

public class EnergyBalanceInfoTest {

    private static JSONObject fixture() throws Exception {
        try (InputStream in = EnergyBalanceInfoTest.class.getResourceAsStream("/energy/getenergybalance.json")) {
            if (in == null)
                throw new AssertionError("Missing test resource /energy/getenergybalance.json");
            return new JSONObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @Test
    public void totalsAreMapped() throws Exception {
        EnergyBalanceInfo i = EnergyBalanceInfo.parse(fixture());
        assertEquals("2026-12-15", i.day);
        assertEquals("2024-03-01", i.oldestDay);
        assertEquals("5min", i.method);
        assertEquals(Integer.valueOf(106), i.intervals);
        assertEquals(34.5469, i.importKwh, 1e-9);
        assertEquals(1.25, i.export, 1e-9);
        assertEquals(40.2, i.house, 1e-9);
        assertEquals(5.5, i.solar, 1e-9);
        assertEquals(1.5, i.solarToHouse, 1e-9);
        assertEquals(1.15, i.solarToGrid, 1e-9);
        assertEquals(2.8, i.solarToBattery, 1e-9);
        assertEquals(34.1, i.gridToHouse, 1e-9);
        assertEquals(0.4, i.gridToBattery, 1e-9);
        assertEquals(3.2, i.batteryIn, 1e-9);
        assertEquals(2.9, i.batteryOut, 1e-9);
        assertEquals(2.8, i.batteryToHouse, 1e-9);
        assertEquals(0.1, i.batteryToGrid, 1e-9);
        assertEquals(15.3, i.selfSufficiency, 1e-9);
    }

    @Test
    public void seriesKeysAreMapped() throws Exception {
        EnergyBalanceInfo i = EnergyBalanceInfo.parse(fixture());
        assertEquals(2, i.series.size());
        EnergyBalancePoint p = i.series.get(0);
        assertEquals("2026-12-15 00:05", p.d);
        assertEquals(4164, p.grid);
        assertEquals(0, p.solar);
        EnergyBalancePoint q = i.series.get(1);
        assertEquals(3000, q.grid);
        assertEquals(150, q.solar);
        assertEquals(10, q.batteryFromGrid);
        assertEquals(20, q.batteryFromSolar);
    }

    @Test
    public void noSeriesGivesEmptyList() throws Exception {
        JSONObject o = fixture();
        o.remove("Series");
        EnergyBalanceInfo i = EnergyBalanceInfo.parse(o);
        assertNotNull(i.series);
        assertTrue(i.series.isEmpty());
    }

    @Test
    public void numbersAsStringsAreParsed() throws Exception {
        EnergyBalanceInfo i = EnergyBalanceInfo.parse(new JSONObject(
                "{\"Import\":\"12.5\",\"Intervals\":\"7\",\"Series\":[{\"d\":\"x\",\"g\":\"100\",\"s\":\"5\",\"bg\":\"1\",\"bs\":\"2\"}]}"));
        assertEquals(12.5, i.importKwh, 1e-9);
        assertEquals(Integer.valueOf(7), i.intervals);
        assertEquals(100, i.series.get(0).grid);
        assertEquals(2, i.series.get(0).batteryFromSolar);
    }

    @Test
    public void missingValuesAndNullSelfSufficiencyAreNull() throws Exception {
        EnergyBalanceInfo i = EnergyBalanceInfo.parse(new JSONObject("{\"Import\":1.0,\"SelfSufficiency\":null,\"Export\":\"n/a\"}"));
        assertNull(i.selfSufficiency);
        assertNull(i.export);
        assertNull(i.house);
        assertNull(i.batteryIn);
        assertNull(i.intervals);
        assertNull(i.day);
        assertEquals(1.0, i.importKwh, 1e-9);
    }

    @Test
    public void errStatusIsVisibleInRoot() throws Exception {
        assertEquals("ERR", new JSONObject("{\"status\":\"ERR\"}").optString("status"));
        assertNull(EnergyBalanceInfo.parse(new JSONObject("{\"status\":\"ERR\"}")).importKwh);
    }

    @Test
    public void queryBuildsSeriesAndValidDay() {
        assertEquals("", EnergyBalanceInfo.query(null, false));
        assertEquals("&series=1", EnergyBalanceInfo.query(null, true));
        assertEquals("&day=2026-12-15", EnergyBalanceInfo.query("2026-12-15", false));
        assertEquals("&series=1&day=2026-12-15", EnergyBalanceInfo.query("2026-12-15", true));
    }

    @Test
    public void queryIgnoresBadDay() {
        assertEquals("", EnergyBalanceInfo.query("2026-12-15&x=1", false));
        assertEquals("&series=1", EnergyBalanceInfo.query("today", true));
        assertEquals("", EnergyBalanceInfo.query("", false));
        assertEquals("", EnergyBalanceInfo.query("2026-1-5", false));
    }

    @Test
    public void intervalsOutOfIntRangeAreNull() throws Exception {
        assertNull(EnergyBalanceInfo.parse(new JSONObject("{\"Intervals\":4294967297}")).intervals);
        assertNull(EnergyBalanceInfo.parse(new JSONObject("{\"Intervals\":0}")).intervals);
        assertNull(EnergyBalanceInfo.parse(new JSONObject("{\"Intervals\":-3}")).intervals);
        assertEquals(Integer.valueOf(106), EnergyBalanceInfo.parse(new JSONObject("{\"Intervals\":\"106\"}")).intervals);
    }
}
