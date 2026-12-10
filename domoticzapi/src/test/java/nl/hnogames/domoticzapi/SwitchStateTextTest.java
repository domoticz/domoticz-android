package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import nl.hnogames.domoticzapi.Utils.SwitchStateText;

public class SwitchStateTextTest {
    @Test
    public void blindsAreOpenOrClosed() {
        for (int type : new int[]{3, 13, 14, 15, 21, 22}) {
            assertEquals("Open", SwitchStateText.forState(type, true));
            assertEquals("Closed", SwitchStateText.forState(type, false));
        }
    }

    @Test
    public void locksAreLockedOrUnlocked() {
        for (int type : new int[]{19, 20}) {
            assertEquals("Locked", SwitchStateText.forState(type, true));
            assertEquals("Unlocked", SwitchStateText.forState(type, false));
        }
    }

    @Test
    public void everythingElseIsOnOrOff() {
        for (int type : new int[]{0, 7, 9, 17, 18}) {
            assertEquals("On", SwitchStateText.forState(type, true));
            assertEquals("Off", SwitchStateText.forState(type, false));
        }
    }
}
