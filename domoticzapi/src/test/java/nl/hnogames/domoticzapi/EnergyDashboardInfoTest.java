package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import nl.hnogames.domoticzapi.Containers.EnergyDashboardInfo;

public class EnergyDashboardInfoTest {

    private static JSONObject fixture() throws Exception {
        try (InputStream in = EnergyDashboardInfoTest.class.getResourceAsStream("/energy/getenergydashboarddevices.json")) {
            byte[] buf = new byte[in.available()];
            int n = in.read(buf);
            return new JSONObject(new String(buf, 0, n, StandardCharsets.UTF_8));
        }
    }

    private static EnergyDashboardInfo settings(String body) throws Exception {
        return EnergyDashboardInfo.parse(new JSONObject("{\"ESettings\":{" + body + "}}"));
    }

    @Test
    public void sampleMapsEveryId() throws Exception {
        EnergyDashboardInfo i = EnergyDashboardInfo.parse(fixture());
        assertEquals(1417, i.getIdP1());
        assertEquals(1661, i.getIdSolar());
        assertEquals(2169, i.getIdBatteryWatt());
        assertEquals(2170, i.getIdBatterySoc());
        assertEquals(-1, i.getIdBatteryVolt());
        assertEquals(-1, i.getIdBatteryEnergyIn());
        assertEquals(-1, i.getIdBatteryEnergyOut());
        assertEquals(1434, i.getIdGas());
        assertEquals(1536, i.getIdWater());
        assertEquals(1452, i.getIdOutsideTempSensor());
        assertEquals(1672, i.getIdTextSensor());
        assertEquals(2174, i.getIdExtra1());
        assertEquals(1685, i.getIdExtra2());
        assertEquals(-1, i.getIdExtra3());
        assertEquals(0, i.getIdAirco().length);
        assertEquals("Usage", i.getExtra1Field());
        assertEquals("Data", i.getExtra3Field());
        assertEquals("car", i.getExtra1Icon());
        assertEquals("heater", i.getExtra2Icon());
        assertEquals("wave", i.getExtra3Icon());
        assertTrue(i.isConvertWaterM3ToLiter());
        assertFalse(i.isDegreeDaysWeighted());
        assertTrue(i.isDisplayFlowWithLines());
        assertTrue(i.isDisplayOutsideTemp());
        assertFalse(i.isDisplayTime());
        assertTrue(i.isUseCustomIcons());
        assertTrue(i.hasAnyDevice());
    }

    @Test
    public void acceptsAllThreeShapes() throws Exception {
        assertEquals(5, EnergyDashboardInfo.parse(new JSONObject("{\"result\":{\"ESettings\":{\"idP1\":5}}}")).getIdP1());
        assertEquals(5, EnergyDashboardInfo.parse(new JSONObject("{\"ESettings\":{\"idP1\":5}}")).getIdP1());
        assertEquals(5, EnergyDashboardInfo.parse(new JSONObject("{\"idP1\":5}")).getIdP1());
    }

    @Test
    public void disabledMinusOneAndOddValuesAreNoDevice() throws Exception {
        EnergyDashboardInfo i = settings("\"idP1\":\"Disabled\",\"idSolar\":-1,\"idGas\":null,\"idWater\":0,\"idExtra1\":true,\"idExtra2\":\"abc\"");
        assertEquals(-1, i.getIdP1());
        assertEquals(-1, i.getIdSolar());
        assertEquals(-1, i.getIdGas());
        assertEquals(-1, i.getIdWater());
        assertEquals(-1, i.getIdExtra1());
        assertEquals(-1, i.getIdExtra2());
        assertEquals(-1, i.getIdExtra3());
        assertFalse(i.hasAnyDevice());
    }

    @Test
    public void numericStringIsParsed() throws Exception {
        assertEquals(1417, settings("\"idP1\":\"1417\"").getIdP1());
    }

    @Test
    public void aircoAsArrayNumberOrString() throws Exception {
        assertEquals(0, settings("\"idAirco\":[]").getIdAirco().length);
        assertArrayEquals(new int[]{12, 13}, settings("\"idAirco\":[12,\"13\"]").getIdAirco());
        assertArrayEquals(new int[]{5}, settings("\"idAirco\":5").getIdAirco());
        assertArrayEquals(new int[]{7}, settings("\"idAirco\":\"7\"").getIdAirco());
        assertEquals(0, settings("\"idAirco\":\"Disabled\"").getIdAirco().length);
    }

    @Test
    public void booleansAcceptBoolStringAndNumber() throws Exception {
        EnergyDashboardInfo i = settings("\"DisplayTime\":true,\"DisplayOutsideTemp\":\"true\",\"UseCustomIcons\":1,\"DisplayFlowWithLines\":0,\"DegreeDaysWeighted\":\"1\",\"ConvertWaterM3ToLiter\":\"no\"");
        assertTrue(i.isDisplayTime());
        assertTrue(i.isDisplayOutsideTemp());
        assertTrue(i.isUseCustomIcons());
        assertFalse(i.isDisplayFlowWithLines());
        assertTrue(i.isDegreeDaysWeighted());
        assertFalse(i.isConvertWaterM3ToLiter());
    }

    @Test
    public void unknownKeysAndNullsAreIgnored() throws Exception {
        EnergyDashboardInfo i = settings("\"foo\":{\"a\":1},\"bar\":[1],\"Extra1Field\":null,\"idP1\":3");
        assertEquals(3, i.getIdP1());
        assertNull(i.getExtra1Field());
    }

    @Test
    public void missingESettingsHasNoDevice() throws Exception {
        assertFalse(EnergyDashboardInfo.parse(new JSONObject("{\"result\":{},\"status\":\"OK\"}")).hasAnyDevice());
        assertFalse(EnergyDashboardInfo.parse(new JSONObject("{}")).hasAnyDevice());
    }

    @Test
    public void errStatusIsVisibleInRoot() throws Exception {
        assertEquals("ERR", new JSONObject("{\"status\":\"ERR\"}").optString("status"));
        assertFalse(EnergyDashboardInfo.parse(new JSONObject("{\"status\":\"ERR\"}")).hasAnyDevice());
    }

    @Test
    public void configuredDeviceIdsDedupedAndOrdered() throws Exception {
        EnergyDashboardInfo i = settings("\"idP1\":10,\"idSolar\":20,\"idGas\":10,\"idWater\":30,\"idExtra1\":20,\"idAirco\":[40,30]");
        assertEquals(Arrays.asList(10, 20, 30, 40), i.configuredDeviceIds());
    }
}
