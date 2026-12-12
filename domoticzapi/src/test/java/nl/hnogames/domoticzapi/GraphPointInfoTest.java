package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.json.JSONObject;
import org.junit.Test;

import nl.hnogames.domoticzapi.Containers.GraphPointInfo;

public class GraphPointInfoTest {
    @Test
    public void airQualityLongRangeRowCarriesAvgMinMax() throws Exception {
        GraphPointInfo g = new GraphPointInfo(new JSONObject(
                "{\"d\":\"2024-05-01\",\"co2_avg\":\"550\",\"co2_min\":\"400\",\"co2_max\":\"900\"}"));
        assertEquals("550", g.getCo2Avg());
        assertEquals("400", g.getCo2Min());
        assertEquals("900", g.getCo2Max());
        assertNull(g.getCo2());
    }

    @Test
    public void p1LongRangeRowCarriesTheTariffs() throws Exception {
        GraphPointInfo g = new GraphPointInfo(new JSONObject(
                "{\"d\":\"2024-05-01\",\"v1\":\"2.5\",\"v2\":\"3\",\"r1\":\"0.5\",\"r2\":\"1\"}"));
        assertEquals("2.5", g.getFirstValue());
        assertEquals("3", g.getSecondValue());
        assertEquals("0.5", g.getPowerReturn());
        assertEquals("1", g.getSecondPowerReturn());
        assertNull(g.getValue());
    }
}
