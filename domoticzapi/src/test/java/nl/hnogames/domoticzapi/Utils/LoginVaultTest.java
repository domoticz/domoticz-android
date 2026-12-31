package nl.hnogames.domoticzapi.Utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public class LoginVaultTest {
    /** Real AES-GCM with keys in memory, in place of the Keystore. */
    private static final class Keys implements LoginVault.Cipher {
        final Map<Integer, SecretKey> keys = new HashMap<>();
        boolean failing;

        private void mayFail() {
            if (failing) throw new IllegalStateException("remote-secret");
        }

        static SecretKey newKey() throws Exception {
            KeyGenerator generator = KeyGenerator.getInstance("AES");
            generator.init(256);
            return generator.generateKey();
        }

        @Override
        public int newestKey() {
            mayFail();
            int newest = 0;
            for (int number : keys.keySet()) newest = Math.max(newest, number);
            return newest;
        }

        @Override
        public boolean hasKey(int number) {
            mayFail();
            return keys.containsKey(number);
        }

        @Override
        public void createKey(int number) throws Exception {
            mayFail();
            assertFalse(keys.containsKey(number));
            keys.put(number, newKey());
        }

        @Override
        public LoginVault.Box encrypt(int number, byte[] plain, byte[] boundTo) throws Exception {
            mayFail();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, keys.get(number));
            cipher.updateAAD(boundTo);
            byte[] data = cipher.doFinal(plain);
            return new LoginVault.Box(cipher.getIV(), data);
        }

        @Override
        public byte[] decrypt(int number, LoginVault.Box box, byte[] boundTo) throws Exception {
            mayFail();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, keys.get(number), new GCMParameterSpec(128, box.iv));
            cipher.updateAAD(boundTo);
            return cipher.doFinal(box.data);
        }
    }

    private final Keys keys = new Keys();
    private final LoginVault vault = new LoginVault(keys);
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
        LoginVault.Opened opened = new LoginVault(keys).open("id", text);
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
        LoginVault restarted = new LoginVault(keys);
        restarted.open("id", text);
        assertEquals(text, restarted.seal("id", logins));
    }

    @Test
    public void aTextDoesNotMoveToAnotherServer() {
        String text = vault.seal("id", logins);
        unreadable(new LoginVault(keys).open("other", text));
        assertNotEquals(text, vault.seal("other", logins));
    }

    @Test
    public void anotherKeyDoesNotOpenIt() throws Exception {
        String text = vault.seal("id", logins);
        keys.keys.put(1, Keys.newKey());
        unreadable(new LoginVault(keys).open("id", text));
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
            LoginVault damaged = new LoginVault(new Keys());
            damaged.open("id", "v1:" + number + ":00:00");
            String text = damaged.seal("id", logins);
            assertTrue(number, text != null && text.startsWith("v1:1:"));
        }
    }

    @Test
    public void aKeyWhichIsGoneGivesItsNumberToNoOther() {
        String text = vault.seal("id", logins);
        keys.keys.clear();
        LoginVault restarted = new LoginVault(keys);
        assertEquals(LoginVault.Status.KEY_GONE, restarted.open("id", text).status);
        assertTrue(restarted.seal("id", logins).startsWith("v1:2:"));
        assertFalse(keys.keys.containsKey(1));
    }

    @Test
    public void aFailingCipherChangesNothingAndSaysNothing() {
        String text = vault.seal("id", logins);
        SecretKey key = keys.keys.get(1);
        keys.failing = true;
        LoginVault restarted = new LoginVault(keys);
        assertNull(restarted.seal("id", logins));
        unreadable(restarted.open("id", text));
        keys.failing = false;
        assertEquals(key, keys.keys.get(1));
        assertEquals(1, keys.keys.size());
        assertEquals(logins, restarted.open("id", text).logins);
    }

    @Test
    public void nothingSecretInItsTexts() {
        LoginVault.Opened opened = vault.open("id", vault.seal("id", logins));
        assertFalse((logins.toString() + opened + vault).contains("secret"));
    }
}
