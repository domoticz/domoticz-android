package nl.hnogames.domoticzapi.Utils;

import java.util.HashMap;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Real AES-GCM with keys in memory, in place of the Keystore. */
public final class FakeKeys implements LoginVault.Cipher {
    public final Map<Integer, SecretKey> keys = new HashMap<>();
    /** Every call fails while set. */
    public boolean failing;
    /** So many of the next decrypts fail. */
    public int failDecrypts;
    public int decrypts;
    public int encrypts;
    /** Encrypting a plain text which holds this fails. */
    public String failFor;
    /** Runs at every encrypt, for what happens meanwhile or for a slow key. */
    public Runnable onEncrypt;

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
        if (keys.containsKey(number)) throw new AssertionError("The key is there already");
        keys.put(number, newKey());
    }

    @Override
    public LoginVault.Box encrypt(int number, byte[] plain, byte[] boundTo) throws Exception {
        mayFail();
        encrypts++;
        if (onEncrypt != null) onEncrypt.run();
        if (failFor != null && new String(plain, java.nio.charset.StandardCharsets.UTF_8).contains(failFor))
            throw new IllegalStateException("remote-secret");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, keys.get(number));
        cipher.updateAAD(boundTo);
        byte[] data = cipher.doFinal(plain);
        return new LoginVault.Box(cipher.getIV(), data);
    }

    @Override
    public byte[] decrypt(int number, LoginVault.Box box, byte[] boundTo) throws Exception {
        mayFail();
        decrypts++;
        if (failDecrypts > 0) {
            failDecrypts--;
            throw new IllegalStateException("remote-secret");
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, keys.get(number), new GCMParameterSpec(128, box.iv));
        cipher.updateAAD(boundTo);
        return cipher.doFinal(box.data);
    }
}
