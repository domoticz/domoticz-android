package nl.hnogames.domoticzapi.Utils;

import androidx.annotation.NonNull;

import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Seals the logins of one server into a text of the form {@code v1:<key no>:<iv>:<data>} and opens it again. A failure
 * never deletes or replaces a key or a sealed text: the caller keeps what it has and tries again later.
 * <p>
 * The text is bound to the unique id of its server, so it cannot be moved to another server entry. A copy of a server,
 * which has its own id, is sealed anew from the logins. Not in use yet.
 */
public final class LoginVault {
    private static final String VERSION = "v1";
    private static final String REMOTE = "remote";
    private static final String LOCAL = "local";
    private static final String TOKEN = "token";
    /** Far more keys than a phone ever makes: a higher number is damage. */
    private static final int MAX_KEY = 1000;

    /** The keys and what they do; {@link KeystoreCipher} on a phone. */
    public interface Cipher {
        /** The highest number of the keys there are, 0 when there is none. */
        int newestKey() throws Exception;

        boolean hasKey(int number) throws Exception;

        /** Makes the key [number]. It fails when that key is there already. */
        void createKey(int number) throws Exception;

        Box encrypt(int number, byte[] plain, byte[] boundTo) throws Exception;

        byte[] decrypt(int number, Box box, byte[] boundTo) throws Exception;
    }

    public static final class Box {
        final byte[] iv;
        final byte[] data;

        public Box(byte[] iv, byte[] data) {
            this.iv = iv;
            this.data = data;
        }
    }

    /** What is sealed. Each may be null. */
    public static final class Logins {
        public final String remotePassword;
        public final String localPassword;
        public final String token;

        public Logins(String remotePassword, String localPassword, String token) {
            this.remotePassword = remotePassword;
            this.localPassword = localPassword;
            this.token = token;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Logins)) return false;
            Logins logins = (Logins) other;
            return Objects.equals(remotePassword, logins.remotePassword)
                    && Objects.equals(localPassword, logins.localPassword)
                    && Objects.equals(token, logins.token);
        }

        @Override
        public int hashCode() {
            return Objects.hash(remotePassword, localPassword, token);
        }

        @NonNull
        @Override
        public String toString() {
            return "Logins";
        }
    }

    public enum Status {
        OPENED,
        /** The text is damaged, of another version or server, or the key failed now. */
        UNREADABLE,
        /** The key it was sealed with is not on this phone: the password has to be entered again. */
        KEY_GONE
    }

    public static final class Opened {
        public final Status status;
        /** Null unless [status] is OPENED. */
        public final Logins logins;

        private Opened(Status status, Logins logins) {
            this.status = status;
            this.logins = logins;
        }

        @NonNull
        @Override
        public String toString() {
            return "Opened(" + status + ")";
        }
    }

    private final Cipher cipher;
    /** The sealed text of each value: an unchanged login must not look like a change. */
    private final Map<String, String> sealed = new HashMap<>();
    /** The highest key number any text was sealed with: a new key never takes the number of one which is gone. */
    private int highestSeen;

    public LoginVault(Cipher cipher) {
        this.cipher = cipher;
    }

    /**
     * The sealed text of [logins] for the server [serverId], or null when they cannot be sealed and read back: the
     * caller then keeps them as they are.
     */
    public synchronized String seal(String serverId, Logins logins) {
        try {
            String plain = encode(logins);
            String key = cacheKey(serverId, plain);
            String text = sealed.get(key);
            if (text != null) return text;

            int number = cipher.newestKey();
            if (number == 0 || number < highestSeen) {
                number = highestSeen + 1;
                cipher.createKey(number);
            }
            byte[] bound = boundTo(number, serverId);
            Box box = cipher.encrypt(number, plain.getBytes(StandardCharsets.UTF_8), bound);
            text = VERSION + ':' + number + ':' + hex(box.iv) + ':' + hex(box.data);
            Opened check = read(serverId, text);
            if (check.status != Status.OPENED || !check.logins.equals(logins)) return null;
            highestSeen = Math.max(highestSeen, number);
            sealed.put(key, text);
            return text;
        } catch (Exception e) {
            // what it says may hold the login: it goes nowhere
            return null;
        }
    }

    public synchronized Opened open(String serverId, String text) {
        Opened opened = read(serverId, text);
        if (opened.status == Status.OPENED) {
            try {
                sealed.put(cacheKey(serverId, encode(opened.logins)), text);
            } catch (JSONException e) {
                // the next seal makes a new text
            }
        }
        return opened;
    }

    private Opened read(String serverId, String text) {
        Opened unreadable = new Opened(Status.UNREADABLE, null);
        try {
            String[] parts = text.split(":", -1);
            if (parts.length != 4 || !VERSION.equals(parts[0])) return unreadable;
            int number = Integer.parseInt(parts[1]);
            if (number <= 0 || number > MAX_KEY) return unreadable;
            // not the last one itself: the next key has to be a number which is read
            if (number < MAX_KEY) highestSeen = Math.max(highestSeen, number);
            if (!cipher.hasKey(number)) return new Opened(Status.KEY_GONE, null);
            byte[] plain = cipher.decrypt(number, new Box(bytes(parts[2]), bytes(parts[3])), boundTo(number, serverId));
            JSONObject json = new JSONObject(new String(plain, StandardCharsets.UTF_8));
            return new Opened(Status.OPENED, new Logins(string(json, REMOTE), string(json, LOCAL), string(json, TOKEN)));
        } catch (Exception e) {
            return unreadable;
        }
    }

    private static String encode(Logins logins) throws JSONException {
        return new JSONObject().put(REMOTE, logins.remotePassword).put(LOCAL, logins.localPassword)
                .put(TOKEN, logins.token).toString();
    }

    private static String string(JSONObject json, String name) throws JSONException {
        return json.has(name) ? json.getString(name) : null;
    }

    private static byte[] boundTo(int number, String serverId) {
        return (VERSION + ':' + number + ':' + serverId).getBytes(StandardCharsets.UTF_8);
    }

    private static String cacheKey(String serverId, String plain) {
        // the plain text is one JSON object, so where the id ends is certain
        return plain + serverId;
    }

    private static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder(bytes.length * 2);
        for (byte b : bytes)
            text.append(Character.forDigit((b >> 4) & 0xf, 16)).append(Character.forDigit(b & 0xf, 16));
        return text.toString();
    }

    private static byte[] bytes(String hex) {
        if (hex.isEmpty() || hex.length() % 2 != 0) throw new IllegalArgumentException();
        byte[] bytes = new byte[hex.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            int high = Character.digit(hex.charAt(2 * i), 16);
            int low = Character.digit(hex.charAt(2 * i + 1), 16);
            if (high < 0 || low < 0) throw new IllegalArgumentException();
            bytes[i] = (byte) (high << 4 | low);
        }
        return bytes;
    }
}
