package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ColorRangesUrlTest {
    @Test
    public void pathIsTheSetUsedCommand() {
        assertEquals("/json.htm?type=command&param=setused&idx=", DomoticzValues.Url.Device.SET_USED_CMD);
        assertTrue(DomoticzValues.Url.Device.SET_USED_CMD.contains("param=setused&"));
    }

    @Test
    public void jsonAndNameAreEncoded() {
        String q = Domoticz.colorRangesQuery(12, "A&B #1 café", "d", "[{\"from\":0,\"to\":5,\"color\":\"#66bb6a\"}]");
        assertEquals("12&name=A%26B+%231+caf%C3%A9&description=d"
                + "&color=%5B%7B%22from%22%3A0%2C%22to%22%3A5%2C%22color%22%3A%22%2366bb6a%22%7D%5D&used=true", q);
    }

    @Test
    public void emptyColourClearsAndStillSendsUsed() {
        assertEquals("7&name=n&description=d&color=&used=true", Domoticz.colorRangesQuery(7, "n", "d", ""));
    }

    @Test
    public void setUsedEncodesNameAndDescription() {
        assertEquals("3&name=A%26B+%231&description=x%26y&setpoint=20.5&used=true",
                Domoticz.deviceUsedQuery(3, "A&B #1", "x&y", "&setpoint=20.5"));
        assertEquals("3&name=&description=&used=true", Domoticz.deviceUsedQuery(3, null, null, null));
    }

    @Test
    public void nullsBecomeEmpty() {
        assertEquals("7&name=&description=&color=&used=true", Domoticz.colorRangesQuery(7, null, null, null));
    }
}
