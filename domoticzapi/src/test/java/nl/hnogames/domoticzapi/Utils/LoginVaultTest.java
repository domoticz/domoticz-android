package nl.hnogames.domoticzapi.Utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;


import javax.crypto.SecretKey;

public class LoginVaultTest {
    private final FakeKeys keys = new FakeKeys();
    private long now = 1000;
    private final LoginVault vault = new LoginVault(keys, () -> now);
    private final LoginVault.Logins logins = new LoginVault.Logins("remote-secret", "local-secret", null);

    private static void unreadable(LoginVault.Opened opened) {
        assertEquals(LoginVault.Status.UNREADABLE, opened.status);
        assertNull(opened.logins);
    }

    @Test
    public void whatIsSealedOpensAgain() {
        String text = vault.seal("id", logins);
        assertTrue(text.startsWith("v1:1:"));
        assertFalse(text.contains("secret"));
        LoginVault.Opened opened = new LoginVault(keys, () -> now).open("id", text);
        assertEquals(LoginVault.Status.OPENED, opened.status);
        assertEquals(logins, opened.logins);
        LoginVault.Logins none = new LoginVault.Logins(null, "", "token");
        assertEquals(none, vault.open("id", vault.seal("id", none)).logins);
    }

    @Test
    public void theSameValueGivesTheSameText() {
        String text = vault.seal("id", logins);
        assertEquals(text, vault.seal("id", new LoginVault.Logins("remote-secret", "local-secret", null)));
        assertNotEquals(text, vault.seal("id", new LoginVault.Logins("changed", "local-secret", null)));
        LoginVault restarted = new LoginVault(keys, () -> now);
        restarted.open("id", text);
        assertEquals(text, restarted.seal("id", logins));
    }

    @Test
    public void aTextDoesNotMoveToAnotherServer() {
        String text = vault.seal("id", logins);
        unreadable(new LoginVault(keys, () -> now).open("other", text));
        assertNotEquals(text, vault.seal("other", logins));
    }

    @Test
    public void anotherKeyDoesNotOpenIt() throws Exception {
        String text = vault.seal("id", logins);
        keys.keys.put(1, FakeKeys.newKey());
        unreadable(new LoginVault(keys, () -> now).open("id", text));
    }

    @Test
    public void damagedAndUnknownTextsAreUnreadable() {
        String text = vault.seal("id", logins);
        for (String damaged : new String[]{text.substring(0, text.length() - 2), text.substring(0, text.length() - 1),
                text.substring(0, 5), "v2" + text.substring(2), "v1:x:00:00", "v1:-1:00:00", "v1:1:zz:00", ""})
            unreadable(vault.open("id", damaged));
    }

    @Test
    public void aDamagedKeyNumberDoesNotStopSealing() {
        for (String number : new String[]{"2147483647", "1001", "1000"}) {
            LoginVault damaged = new LoginVault(new FakeKeys());
            damaged.open("id", "v1:" + number + ":00:00");
            String text = damaged.seal("id", logins);
            assertTrue(number, text != null && text.startsWith("v1:1:"));
        }
    }

    @Test
    public void aKeyWhichIsGoneGivesItsNumberToNoOther() {
        String text = vault.seal("id", logins);
        keys.keys.clear();
        LoginVault restarted = new LoginVault(keys, () -> now);
        assertEquals(LoginVault.Status.KEY_GONE, restarted.open("id", text).status);
        assertTrue(restarted.seal("id", logins).startsWith("v1:2:"));
        assertFalse(keys.keys.containsKey(1));
    }

    @Test
    public void aFailingCipherChangesNothingAndSaysNothing() {
        String text = vault.seal("id", logins);
        SecretKey key = keys.keys.get(1);
        keys.failing = true;
        LoginVault restarted = new LoginVault(keys, () -> now);
        assertNull(restarted.seal("id", logins));
        unreadable(restarted.open("id", text));
        keys.failing = false;
        now += LoginVault.RETRY_AFTER_MILLIS;
        assertEquals(key, keys.keys.get(1));
        assertEquals(1, keys.keys.size());
        assertEquals(logins, restarted.open("id", text).logins);
    }

    @Test
    public void aFailureToSealIsRememberedForAWhile() {
        keys.failing = true;
        assertNull(vault.seal("id", logins));
        keys.failing = false;
        assertNull(vault.seal("other", logins));
        assertEquals(0, keys.encrypts);
        now += LoginVault.RETRY_AFTER_MILLIS;
        assertNotNull(vault.seal("id", logins));
    }

    @Test
    public void nothingSecretInItsTexts() {
        LoginVault.Opened opened = vault.open("id", vault.seal("id", logins));
        assertFalse((logins.toString() + opened + vault).contains("secret"));
    }

    @Test
    public void whatIsRememberedHoldsNoPassword() {
        String text = vault.seal("id", logins);
        new LoginVault(keys, () -> now).open("id", text);
        vault.open("id", text);
        vault.open("other", text);
        assertFalse(vault.cacheKeys().isEmpty());
        for (String key : vault.cacheKeys()) assertTrue(key, key.matches("[0-9a-f]{64}"));
    }

    @Test
    public void whatWasOpenedDoesNotReachTheKeysAgain() {
        String text = vault.seal("id", logins);
        vault.open("id", text);
        int decrypts = keys.decrypts;
        keys.failing = true;
        assertEquals(logins, vault.open("id", text).logins);
        assertEquals(text, vault.seal("id", logins));
        assertEquals(decrypts, keys.decrypts);
    }

    @Test
    public void whatIsRememberedIsBounded() {
        for (int i = 0; i < LoginVault.CACHE_SIZE + 5; i++) {
            vault.open("id" + i, vault.seal("id" + i, logins));
            vault.open("other" + i, "v2:" + i);
        }
        assertEquals(LoginVault.CACHE_SIZE, vault.cacheSize());
    }

    @Test
    public void aTextWhichIsTooLongIsUnreadable() {
        vault.seal("id", logins);
        StringBuilder data = new StringBuilder();
        while (data.length() <= LoginVault.MAX_HEX) data.append("00");
        int decrypts = keys.decrypts;
        unreadable(vault.open("id", "v1:1:00:" + data));
        assertEquals(decrypts, keys.decrypts);
    }

    @Test
    public void oneFailureToDecryptIsTriedAgainAtOnce() {
        String text = vault.seal("id", logins);
        keys.failDecrypts = 1;
        assertEquals(logins, new LoginVault(keys, () -> now).open("id", text).logins);
    }

    @Test
    public void aFailureIsBelievedForAWhileAndThenTriedAgain() {
        String text = vault.seal("id", logins);
        LoginVault restarted = new LoginVault(keys, () -> now);
        keys.failDecrypts = 2;
        unreadable(restarted.open("id", text));
        int decrypts = keys.decrypts;
        now += LoginVault.RETRY_AFTER_MILLIS - 1;
        unreadable(restarted.open("id", text));
        assertEquals(decrypts, keys.decrypts);
        assertFalse(restarted.isLasting("id", text));
        now += 1;
        assertEquals(logins, restarted.open("id", text).logins);
        assertFalse(restarted.isLasting("id", text));
    }

    @Test
    public void aFailureIsLastingWhenItFailsAgainLater() {
        String text = vault.seal("id", logins);
        keys.keys.clear();
        LoginVault restarted = new LoginVault(keys, () -> now);
        assertEquals(LoginVault.Status.KEY_GONE, restarted.open("id", text).status);
        assertFalse(restarted.isLasting("id", text));
        now += LoginVault.RETRY_AFTER_MILLIS;
        assertEquals(LoginVault.Status.KEY_GONE, restarted.open("id", text).status);
        assertTrue(restarted.isLasting("id", text));
    }
}
