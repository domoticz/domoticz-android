package nl.hnogames.domoticzapi.Utils;

import nl.hnogames.domoticzapi.DomoticzValues;

/**
 * The status text a switch gets for an on/off position. The position is the one DevicesInfo.getStatusBoolean reads:
 * a blind that is Open and a lock that is Locked are "on", Closed and Unlocked are "off".
 */
public final class SwitchStateText {
    private SwitchStateText() {
    }

    public static String forState(int switchTypeVal, boolean on) {
        switch (switchTypeVal) {
            case DomoticzValues.Device.Type.Value.BLINDS:
            case DomoticzValues.Device.Type.Value.BLINDPERCENTAGE:
            case DomoticzValues.Device.Type.Value.BLINDPERCENTAGESTOP:
            case DomoticzValues.Device.Type.Value.BLINDSTOP:
            case DomoticzValues.Device.Type.Value.BLINDVENETIAN:
            case DomoticzValues.Device.Type.Value.BLINDVENETIANUS:
                return on ? DomoticzValues.Device.Blind.State.OPEN : DomoticzValues.Device.Blind.State.CLOSED;
            case DomoticzValues.Device.Type.Value.DOORLOCK:
            case DomoticzValues.Device.Type.Value.DOORLOCKINVERTED:
                return on ? DomoticzValues.Device.Door.State.LOCKED : DomoticzValues.Device.Door.State.UNLOCKED;
            default:
                return on ? DomoticzValues.Device.Blind.State.ON : DomoticzValues.Device.Blind.State.OFF;
        }
    }
}
