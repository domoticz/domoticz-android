package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.json.JSONException;
import org.junit.Test;

import java.util.ArrayList;

import nl.hnogames.domoticzapi.Containers.PlanInfo;
import nl.hnogames.domoticzapi.Interfaces.PlansReceiver;

public class PlansReplyTest {
    private ArrayList<PlanInfo> plans;
    private Exception failure;

    private final PlansReceiver receiver = new PlansReceiver() {
        @Override
        public void OnReceivePlans(ArrayList<PlanInfo> received) {
            plans = received;
        }

        @Override
        public void onError(Exception error) {
            failure = error;
        }
    };

    @Test
    public void aServerWithoutPlansGivesAnEmptyList() {
        Domoticz.plansParser(receiver).onError(new JSONException("No value for result"));
        assertEquals(new ArrayList<PlanInfo>(), plans);
        assertNull(failure);
    }

    @Test
    public void anotherErrorStaysAnError() {
        Exception error = new Exception("timeout");
        Domoticz.plansParser(receiver).onError(error);
        assertSame(error, failure);
        assertNull(plans);
    }

    @Test
    public void thePlansAreRead() {
        Domoticz.plansParser(receiver).parseResult("[{\"idx\":\"2\",\"Name\":\"Kitchen\",\"Devices\":3,\"Order\":\"1\"}]");
        assertEquals("Kitchen", plans.get(0).getName());
        assertEquals(2, plans.get(0).getIdx());
    }
}
