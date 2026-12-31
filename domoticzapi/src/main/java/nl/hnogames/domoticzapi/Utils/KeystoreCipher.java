package nl.hnogames.domoticzapi.Utils;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Enumeration;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * AES-256-GCM with keys which stay in the Android Keystore. No user authentication: the app reads its logins in the
 * background too. Nothing here deletes a key.
 */
public final class KeystoreCipher implements LoginVault.Cipher {
    private static final String STORE = "AndroidKeyStore";
    private static final String ALIAS = "domoticz_login_";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int TAG_BITS = 128;
    private static final Object KEY_LOCK = new Object();

    private static KeyStore store() throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance(STORE);
        store.load(null);
        return store;
    }

    @Override
    public int newestKey() throws Exception {
        int newest = 0;
        Enumeration<String> aliases = store().aliases();
        while (aliases.hasMoreElements()) {
            String alias = aliases.nextElement();
            if (alias.startsWith(ALIAS))
                newest = Math.max(newest, Integer.parseInt(alias.substring(ALIAS.length())));
        }
        return newest;
    }

    @Override
    public boolean hasKey(int number) throws Exception {
        return store().containsAlias(ALIAS + number);
    }

    @Override
    public void createKey(int number) throws Exception {
        synchronized (KEY_LOCK) {
            // generating under a name which is taken would replace that key
            if (hasKey(number)) throw new IllegalStateException("The key is there already");
            KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
            generator.init(new KeyGenParameterSpec.Builder(ALIAS + number,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build());
            generator.generateKey();
        }
    }

    private static SecretKey key(int number) throws Exception {
        return (SecretKey) store().getKey(ALIAS + number, null);
    }

    @Override
    public LoginVault.Box encrypt(int number, byte[] plain, byte[] boundTo) throws Exception {
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        // the keystore chooses the iv
        cipher.init(Cipher.ENCRYPT_MODE, key(number));
        cipher.updateAAD(boundTo);
        byte[] data = cipher.doFinal(plain);
        return new LoginVault.Box(cipher.getIV(), data);
    }

    @Override
    public byte[] decrypt(int number, LoginVault.Box box, byte[] boundTo) throws Exception {
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, key(number), new GCMParameterSpec(TAG_BITS, box.iv));
        cipher.updateAAD(boundTo);
        return cipher.doFinal(box.data);
    }
}
