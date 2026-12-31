package nl.hnogames.domoticzapi.Utils;

import androidx.annotation.NonNull;

import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Seals the logins of one server into a text of the form {@code v1:<key no>:<iv>:<data>} and opens it again. A failure
 * never deletes or replaces a key or a sealed text: the caller keeps what it has and tries again later.
 * <p>
 * The text is bound to a name the caller gives, so it cannot be moved to another server entry or be taken for another
 * kind of secret. What was opened or failed is remembered, so most calls do not reach the keys or wait for them.
 */
public final class LoginVault {
    private static final String VERSION = "v1";
    private static final String REMOTE = "remote";
    private static final String LOCAL = "local";
    private static final String TOKEN = "token";
    /** Far more keys than a phone ever makes: a higher number is damage. */
    private static final int MAX_KEY = 1000;
    /** How many of each are remembered. */
    static final int CACHE_SIZE = 128;
    /** How long a failure to open is believed before the keys are asked again. */
    static final long RETRY_AFTER_MILLIS = 30_000;
    /** Far longer than any login, cookie or code: a longer part is damage. */
    static final int MAX_HEX = 64 * 1024;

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

    /** A time which only goes forward. */
    public interface Clock {
        long millis();
    }

    private static final class Failure {
        final Status status;
        final long at;
        final boolean lasting;

        Failure(Status status, long at, boolean lasting) {
            this.status = status;
            this.at = at;
            this.lasting = lasting;
        }
    }

    private final Cipher cipher;
    private final Clock clock;
    /** Guards the three maps only, so that what is remembered never waits for the keys. Their names are hashes. */
    private final Object cacheLock = new Object();
    /** The sealed text of each value: an unchanged login must not look like a change. */
    private final Map<String, String> sealed = bounded();
    private final Map<String, Logins> opened = bounded();
    private final Map<String, Failure> failed = bounded();
    /** When a value could not be sealed: a save must not ask failing keys each time. */
    private final Map<String, Long> unsealed = bounded();
    /** The highest key number any text was sealed with: a new key never takes the number of one which is gone. */
    private int highestSeen;

    public LoginVault(Cipher cipher) {
        this(cipher, () -> System.nanoTime() / 1_000_000);
    }

    public LoginVault(Cipher cipher, Clock clock) {
        this.cipher = cipher;
        this.clock = clock;
    }

    /**
     * The sealed text of [logins] under the name [boundTo], or null when they cannot be sealed and read back: the
     * caller then keeps them as they are.
     */
    public String seal(String boundTo, Logins logins) {
        try {
            String plain = encode(logins);
            // the plain text is one JSON object, so where the name starts is certain
            String key = hash(plain + boundTo);
            String text = sealedText(key);
            if (text != null) return text;
            synchronized (this) {
                text = sealedText(key);
                if (text != null) return text;
                if (failedToSeal(plain)) return null;

                int number = cipher.newestKey();
                if (number == 0 || number < highestSeen) {
                    number = highestSeen + 1;
                    cipher.createKey(number);
                }
                byte[] bound = boundTo(number, boundTo);
                Box box = cipher.encrypt(number, plain.getBytes(StandardCharsets.UTF_8), bound);
                text = VERSION + ':' + number + ':' + hex(box.iv) + ':' + hex(box.data);
                Opened check = read(boundTo, text);
                if (check.status != Status.OPENED || !check.logins.equals(logins)) return sealingFailed(plain);
                highestSeen = Math.max(highestSeen, number);
                synchronized (cacheLock) {
                    sealed.put(key, text);
                    // what was sealed here can always be opened here, also while the keys fail
                    opened.put(openKey(boundTo, text), logins);
                    failed.remove(openKey(boundTo, text));
                }
                return text;
            }
        } catch (Exception e) {
            // what it says may hold the login: it goes nowhere
            try {
                return sealingFailed(encode(logins));
            } catch (JSONException ignored) {
                return null;
            }
        }
    }

    private boolean failedToSeal(String plain) {
        synchronized (cacheLock) {
            Long at = unsealed.get(hash(plain));
            return at != null && clock.millis() - at < RETRY_AFTER_MILLIS;
        }
    }

    private String sealingFailed(String plain) {
        synchronized (cacheLock) {
            unsealed.put(hash(plain), clock.millis());
        }
        return null;
    }

    /**
     * Opens [text], which was sealed under [boundTo]. A failure is tried once more at once, and then believed for
     * {@link #RETRY_AFTER_MILLIS}.
     */
    public Opened open(String boundTo, String text) {
        String key = openKey(boundTo, text);
        Opened known = remembered(key);
        if (known != null) return known;
        synchronized (this) {
            known = remembered(key);
            if (known != null) return known;
            Opened result = read(boundTo, text);
            if (result.status != Status.OPENED) result = read(boundTo, text);
            remember(key, boundTo, text, result);
            return result;
        }
    }

    /** Whether [text] failed to open again, a while after it had failed: only then is it worth telling the user. */
    public boolean isLasting(String boundTo, String text) {
        synchronized (cacheLock) {
            Failure failure = failed.get(openKey(boundTo, text));
            return failure != null && failure.lasting;
        }
    }

    private String sealedText(String key) {
        synchronized (cacheLock) {
            return sealed.get(key);
        }
    }

    private Opened remembered(String key) {
        synchronized (cacheLock) {
            Logins logins = opened.get(key);
            if (logins != null) return new Opened(Status.OPENED, logins);
            Failure failure = failed.get(key);
            if (failure != null && clock.millis() - failure.at < RETRY_AFTER_MILLIS)
                return new Opened(failure.status, null);
            return null;
        }
    }

    private void remember(String key, String boundTo, String text, Opened result) {
        String plain = null;
        if (result.status == Status.OPENED) {
            try {
                plain = encode(result.logins);
            } catch (JSONException e) {
                // the next seal makes a new text
            }
        }
        synchronized (cacheLock) {
            if (result.status == Status.OPENED) {
                opened.put(key, result.logins);
                failed.remove(key);
                if (plain != null) sealed.put(hash(plain + boundTo), text);
            } else {
                // one which is there already is old enough, or the keys would not have been asked
                failed.put(key, new Failure(result.status, clock.millis(), failed.containsKey(key)));
            }
        }
    }

    /** The names under which something is remembered, for tests. */
    Set<String> cacheKeys() {
        synchronized (cacheLock) {
            Set<String> keys = new HashSet<>(sealed.keySet());
            keys.addAll(opened.keySet());
            keys.addAll(failed.keySet());
            return keys;
        }
    }

    /** How much is remembered, for tests. */
    int cacheSize() {
        synchronized (cacheLock) {
            return Math.max(sealed.size(), Math.max(opened.size(), failed.size()));
        }
    }

    private static <V> Map<String, V> bounded() {
        return new LinkedHashMap<String, V>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> eldest) {
                return size() > CACHE_SIZE;
            }
        };
    }

    private static String openKey(String boundTo, String text) {
        return hash(boundTo.length() + ":" + boundTo + text);
    }

    private static String hash(String value) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            // every Android has it
            throw new IllegalStateException(e);
        }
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

    private static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder(bytes.length * 2);
        for (byte b : bytes)
            text.append(Character.forDigit((b >> 4) & 0xf, 16)).append(Character.forDigit(b & 0xf, 16));
        return text.toString();
    }

    private static byte[] bytes(String hex) {
        if (hex.isEmpty() || hex.length() > MAX_HEX || hex.length() % 2 != 0) throw new IllegalArgumentException();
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
