package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertFalse;

import org.json.JSONObject;
import org.junit.Test;

import nl.hnogames.domoticzapi.Containers.CameraInfo;
import nl.hnogames.domoticzapi.Containers.SettingsInfo;
import nl.hnogames.domoticzapi.Containers.UserInfo;

/** toString() ends up in logcat and on the debug screen. */
public class SecretToStringTest {
    @Test
    public void userHasNoPassword() throws Exception {
        assertFalse(new UserInfo(new JSONObject().put("Username", "jan").put("Password", "s3cret")).toString().contains("s3cret"));
    }

    @Test
    public void settingsHaveNoSecurityPassword() throws Exception {
        JSONObject row = new JSONObject().put("SecPassword", "s3cret").put("SecOnDelay", 30);
        assertFalse(new SettingsInfo(row).toString().contains("s3cret"));
    }

    @Test
    public void cameraHasNoPassword() throws Exception {
        JSONObject row = new JSONObject()
                .put("idx", "1").put("Name", "Door").put("Enabled", "true")
                .put("Password", "s3cret").put("ImageURL", "snapshot.cgi?pwd=s3cret");
        assertFalse(new CameraInfo(row).toString().contains("s3cret"));
    }
}
