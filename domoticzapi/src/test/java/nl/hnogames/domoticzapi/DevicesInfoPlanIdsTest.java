package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import nl.hnogames.domoticzapi.Containers.DevicesInfo;

public class DevicesInfoPlanIdsTest {
    private static DevicesInfo device(String plans) throws Exception {
        return new DevicesInfo(new JSONObject("{\"idx\":\"7\",\"Name\":\"Lamp\"" + plans + "}"));
    }

    @Test
    public void thePlanIdsAreReadWithoutZeroAndDoubles() throws Exception {
        assertEquals(Arrays.asList(2, 5), device(",\"PlanIDs\":[0,2,5,2,-1]").getPlanIds());
    }

    @Test
    public void noArrayOrSomethingElseIsNoRoom() throws Exception {
        assertEquals(Collections.emptyList(), device("").getPlanIds());
        assertEquals(Collections.emptyList(), device(",\"PlanID\":\"3\"").getPlanIds());
        assertEquals(Collections.emptyList(), device(",\"PlanIDs\":\"3\"").getPlanIds());
        assertEquals(Collections.emptyList(), device(",\"PlanIDs\":[0]").getPlanIds());
    }
}
