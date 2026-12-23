package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import nl.hnogames.domoticzapi.Containers.DevicesInfo;
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver;
import nl.hnogames.domoticzapi.Interfaces.SceneDevicesReceiver;
import nl.hnogames.domoticzapi.Parsers.DevicesParser;
import nl.hnogames.domoticzapi.Parsers.SceneDevicesParser;

public class SceneLookupTest {
    private static final String SCENE = "{\"idx\":\"5\",\"Name\":\"Lamps\",\"Type\":\"Group\",\"Status\":\"Mixed\",\"Timers\":\"false\"}";
    private static final String DEVICE = "{\"idx\":\"5\",\"Name\":\"Porch\",\"Type\":\"Light/Switch\",\"Status\":\"Off\",\"Timers\":\"false\"}";

    private final List<DevicesInfo> found = new ArrayList<>();

    private DevicesInfo find(boolean sceneOrGroup, String rows) {
        found.clear();
        new DevicesParser(new DevicesReceiver() {
            @Override
            public void onReceiveDevices(ArrayList<DevicesInfo> devices) {
            }

            @Override
            public void onReceiveDevice(DevicesInfo device) {
                found.add(device);
            }

            @Override
            public void onError(Exception error) {
            }
        }, 5, sceneOrGroup).parseResult("[" + rows + "]");
        assertEquals(1, found.size());
        return found.get(0);
    }

    @Test
    public void aDeviceNeverStandsInForASceneNorTheOtherWay() {
        assertNull(find(true, DEVICE));
        assertNull(find(false, SCENE));
        assertEquals("Lamps", find(true, DEVICE + "," + SCENE).getName());
        assertEquals("Porch", find(false, SCENE + "," + DEVICE).getName());
    }

    private final List<String> members = new ArrayList<>();

    private final SceneDevicesReceiver receiver = new SceneDevicesReceiver() {
        @Override
        public void onReceiveSceneDevices(List<Integer> deviceIds) {
            members.add(deviceIds.toString());
        }

        @Override
        public void onError(Exception error) {
            members.add("error");
        }
    };

    @Test
    public void membersAreReadByDeviceIdxAndARowWithoutOneFailsTheReply() {
        new SceneDevicesParser(receiver).parseResult("[{\"ID\":\"9\",\"DevRealIdx\":\"659\"},{\"ID\":\"11\",\"DevRealIdx\":\"658\"}]");
        new SceneDevicesParser(receiver).parseResult("[{\"DevRealIdx\":\"659\"},{\"ID\":\"11\"}]");
        assertArrayEquals(Arrays.asList("[659, 658]", "error").toArray(), members.toArray());
    }
}
