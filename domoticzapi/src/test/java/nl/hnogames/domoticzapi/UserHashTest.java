package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;

import org.json.JSONObject;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;

import nl.hnogames.domoticzapi.Containers.ConfigInfo;
import nl.hnogames.domoticzapi.Containers.UserInfo;

/** The hash of a user's password is as good as the password at a login, so no saved config holds it. */
public class UserHashTest {
    private static final String HASH = "5f4dcc3b5aa765d61d8327deb882cf99";
    /** A config as the version before wrote it: one user, "tester", with the hash above. */
    private static final String OLD_FILE = "rO0ABXNyAC1ubC5obm9nYW1lcy5kb21vdGljemFwaS5Db250YWluZXJzLkNvbmZpZ0luZm8Vz8AFV+XRlQIAFkQAGURlZ3JlZURheXNCYXNlVGVtcGVyYXR1cmVaAA9FbmFibGVUYWJDdXN0b21aABJFbmFibGVUYWJEYXNoYm9hcmRaABNFbmFibGVUYWJGbG9vcnBsYW5zWgAPRW5hYmxlVGFiTGlnaHRzWgAORW5hYmxlVGFiUHJveHlaAA9FbmFibGVUYWJTY2VuZXNaAA1FbmFibGVUYWJUZW1wWgAQRW5hYmxlVGFiVXRpbGl0eVoAEEVuYWJsZVRhYldlYXRoZXJJABVGaXZlTWludXRlSGlzdG9yeURheXNEAAhMYXRpdHVkZUQACUxvbmdpdHVkZVoAEVNob3dVcGRhdGVkRWZmZWN0RAAJVGVtcFNjYWxlRAAJV2luZFNjYWxlSgAMZGF0ZU9mQ29uZmlnTAANRGFzaGJvYXJkVHlwZXQAEkxqYXZhL2xhbmcvU3RyaW5nO0wACFRlbXBTaWducQB+AAFMAAhXaW5kU2lnbnEAfgABTAAIbGFuZ3VhZ2VxAH4AAUwABm1Vc2Vyc3QAFUxqYXZhL3V0aWwvQXJyYXlMaXN0O3hwAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAABwdAABQ3QAA20vc3BzcgATamF2YS51dGlsLkFycmF5TGlzdHiB0h2Zx2GdAwABSQAEc2l6ZXhwAAAAAXcEAAAAAXNyACtubC5obm9nYW1lcy5kb21vdGljemFwaS5Db250YWluZXJzLlVzZXJJbmZvUk9US8O02pACAAVaAAdFbmFibGVkSQAGUmlnaHRzSQADaWR4TAAIUGFzc3dvcmRxAH4AAUwACFVzZXJuYW1lcQB+AAF4cAEAAAABAAAAA3QAIDVmNGRjYzNiNWFhNzY1ZDYxZDgzMjdkZWI4ODJjZjk5dAAGdGVzdGVyeA==";

    private static byte[] save(ConfigInfo config) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(config);
        }
        return bytes.toByteArray();
    }

    private static boolean holdsHash(byte[] bytes) {
        return new String(bytes, StandardCharsets.ISO_8859_1).contains(HASH);
    }

    private static ConfigInfo fromServer() throws Exception {
        ConfigInfo config = new ConfigInfo(new JSONObject());
        ArrayList<UserInfo> users = new ArrayList<>();
        users.add(new UserInfo(new JSONObject().put("Username", "tester").put("Password", HASH).put("Rights", 1)));
        config.setUsers(users);
        return config;
    }

    @Test
    public void aSavedConfigHoldsNoHash() throws Exception {
        assertFalse(holdsHash(save(fromServer())));
        assertFalse(new Gson().toJson(fromServer()).contains(HASH));
    }

    @Test
    public void anOldFileStillLoadsAndLosesTheHash() throws Exception {
        byte[] old = Base64.getDecoder().decode(OLD_FILE);
        assertTrue(holdsHash(old));
        ConfigInfo config;
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(old))) {
            config = (ConfigInfo) in.readObject();
        }
        assertEquals("C", config.getTempSign());
        assertEquals("tester", config.getUsers().get(0).getUsername());
        assertEquals(1, config.getUsers().get(0).getRights());
        assertEquals(3, config.getUsers().get(0).getIdx());
        assertTrue(config.getUsers().get(0).isEnabled());
        assertFalse(holdsHash(save(config)));
    }
}
