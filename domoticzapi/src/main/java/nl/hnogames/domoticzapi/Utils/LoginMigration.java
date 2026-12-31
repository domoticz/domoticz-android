package nl.hnogames.domoticzapi.Utils;

import android.content.SharedPreferences;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Seals the passwords and session cookies which older versions stored in clear text. The stored JSON is changed where
 * the passwords are and nowhere else, in one commit: all of it happens or none. Nothing here logs what it reads.
 */
public final class LoginMigration {
    private static final String LIST = "remote_servers";
    private static final String ACTIVE = "active_server";
    /** Where the oldest versions kept the passwords of their one server. */
    private static final String[] OLD_PASSWORDS = {"remote_server_password", "local_server_password"};
    private static final String REMOTE = "REMOTE_SERVER_PASSWORD";
    private static final String LOCAL = "LOCAL_SERVER_PASSWORD";
    private static final String LOGIN_ID = "LOGIN_ID";
    private static final String LOGIN_SEALED = "LOGIN_SEALED";
    /** How often it starts over when the servers were saved while it sealed. */
    private static final int ATTEMPTS = 3;

    /**
     * The patterns for damaged copies, in a class of their own: a pattern which the engine of a phone does not take must
     * not fail this class, which every start uses.
     */
    private static final class Patterns {
        /** A field which holds a password or the hash of one, also in a text which does not parse. */
        private static final Pattern PASSWORD = Pattern.compile(
                "(\"[a-z_]*password\"\\s*:\\s*)(\"(?:[^\"\\\\]++|\\\\.)*+(?:\"|\\\\?\\z)|[^\"\\s,:\\[\\]\\{\\}]++)",
                Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
        /** The value of a field of a server stored as a quoted string, up to its closing quote. */
        private static final String QUOTED_VALUE = "((?:[^\"\\\\]++|\\\\\\\\(?:\\\\.|[^\\\\])|\\\\[^\"\\\\])*+)";
        private static final Pattern QUOTED_PASSWORD = Pattern.compile(
                "(\\\\\"[a-z_]*password\\\\\"\\s*:\\s*\\\\\")" + QUOTED_VALUE, Pattern.CASE_INSENSITIVE);
        /** An address or folder, which can hold a login in front of an "@". */
        private static final Pattern ADDRESS = Pattern.compile(
                "(\"[a-z_]*_(url|directory)\"\\s*:\\s*\")((?:[^\"\\\\]++|\\\\.)*+)", Pattern.CASE_INSENSITIVE);
        private static final Pattern QUOTED_ADDRESS = Pattern.compile(
                "(\\\\\"[a-z_]*_(url|directory)\\\\\"\\s*:\\s*\\\\\")" + QUOTED_VALUE, Pattern.CASE_INSENSITIVE);
    }

    /** Also as JSON can write it, with escaped slashes. */
    private static final Pattern SCHEME = Pattern.compile("^\\s*[a-z][a-z0-9+.-]*:(?:\\\\*/){2}",
            Pattern.CASE_INSENSITIVE);

    private LoginMigration() {
    }

    /** {@link #run} on a thread of its own. */
    public static void runLater(SharedPreferences prefs, File backupDir) {
        new Thread(() -> run(prefs, backupDir), "login-seal").start();
    }

    /**
     * Seals the session cookies, whatever happens to the rest. Then seals the passwords stored in clear text, takes the two password preferences of the oldest versions away and then the
     * passwords out of the copies of damaged lists. A server which cannot be sealed stays as it is. Asks the keys, so
     * never on the main thread.
     *
     * @return false when the passwords could not be stored: the next start tries again
     */
    public static boolean run(SharedPreferences prefs, File backupDir) {
        SessionUtil.sealStored(prefs);
        try {
            for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
                String[] stored = ServerUtil.locked(() -> read(prefs));
                // nothing is written while the list cannot be read
                if (!ServerUtil.isReadableServerList(stored[0]))
                    return false;
                // the keys are asked without the lock
                String[] sealed = seal(stored[0], stored[1]);
                Boolean done = ServerUtil.locked(() -> Arrays.equals(stored, read(prefs))
                        ? store(prefs, stored, sealed) : null);
                if (done == null)
                    continue;
                if (done)
                    stripCopies(backupDir);
                return done;
            }
        } catch (Throwable e) {
            // also errors, as of a class which cannot be set up: the start of the app goes on
            // what it says may quote the stored text: it goes nowhere
        }
        return false;
    }

    private static String[] read(SharedPreferences prefs) {
        return new String[]{prefs.getString(LIST, null), prefs.getString(ACTIVE, null)};
    }

    private static boolean store(SharedPreferences prefs, String[] stored, String[] sealed) {
        Map<String, String> before = new HashMap<>();
        SharedPreferences.Editor editor = prefs.edit();
        String[] keys = {LIST, ACTIVE};
        for (int i = 0; i < keys.length; i++) {
            if (Objects.equals(stored[i], sealed[i]))
                continue;
            before.put(keys[i], stored[i]);
            editor.putString(keys[i], sealed[i]);
        }
        // without a list of servers these can be the only place a login is kept
        if (hasEntries(stored[0]))
            for (String key : OLD_PASSWORDS) {
                if (!prefs.contains(key))
                    continue;
                before.put(key, prefs.getString(key, ""));
                editor.remove(key);
            }
        if (before.isEmpty() || editor.commit())
            return true;
        // a commit which failed still changed what is read: that is undone
        SharedPreferences.Editor back = prefs.edit();
        for (Map.Entry<String, String> entry : before.entrySet())
            back.putString(entry.getKey(), entry.getValue());
        back.apply();
        return false;
    }

    private static boolean hasEntries(String list) {
        JsonElement parsed = parse(list);
        return parsed != null && parsed.isJsonArray() && parsed.getAsJsonArray().size() > 0;
    }

    private static JsonElement parse(String text) {
        if (UsefulBits.isEmpty(text))
            return null;
        try {
            return JsonParser.parseString(text);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The list and the active server with their passwords sealed; a text where nothing was is given back itself. */
    private static String[] seal(String list, String active) {
        // nulls are kept: an entry which cannot be read stays what it was
        Gson gson = new GsonBuilder().serializeNulls().create();
        Set<String> taken = new HashSet<>();
        Map<List<String>, String> ids = new HashMap<>();
        String[] result = {list, active};

        JsonElement servers = parse(list);
        if (servers != null && servers.isJsonArray()) {
            for (JsonElement entry : servers.getAsJsonArray()) {
                // the id of a sealed text stays its own
                if (entry.isJsonObject() && entry.getAsJsonObject().has(LOGIN_SEALED) && !hasPassword(entry.getAsJsonObject()))
                    taken.add(text(entry.getAsJsonObject(), LOGIN_ID));
            }
            boolean changed = false;
            for (JsonElement entry : servers.getAsJsonArray()) {
                if (!entry.isJsonObject() || !isReadable(entry.getAsJsonObject()))
                    continue;
                JsonObject server = entry.getAsJsonObject();
                String id = text(server, LOGIN_ID);
                if (UsefulBits.isEmpty(id) || taken.contains(id))
                    id = UUID.randomUUID().toString();
                List<String> login = login(server);
                if (seal(server, id)) {
                    taken.add(id);
                    ids.put(login, id);
                    changed = true;
                }
            }
            if (changed)
                result[0] = gson.toJson(servers);
        }

        JsonElement current = parse(active);
        if (current != null && current.isJsonObject() && isReadable(current.getAsJsonObject())) {
            JsonObject server = current.getAsJsonObject();
            // the same login of the same server is one sealed text
            String id = ids.get(login(server));
            if (id == null)
                id = text(server, LOGIN_ID);
            if (UsefulBits.isEmpty(id))
                id = UUID.randomUUID().toString();
            if (seal(server, id))
                result[1] = gson.toJson(server);
        }
        return result;
    }

    private static boolean isReadable(JsonObject server) {
        try {
            return ServerUtil.isReadableEntry(new JSONObject(server.toString()));
        } catch (JSONException e) {
            return false;
        }
    }

    private static String text(JsonObject server, String key) {
        JsonElement value = server.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }

    private static boolean hasPassword(JsonObject server) {
        return !text(server, REMOTE).isEmpty() || !text(server, LOCAL).isEmpty();
    }

    private static List<String> login(JsonObject server) {
        return Arrays.asList(text(server, "SERVER_UNIQUE_ID"), text(server, "SERVER_NAME"), text(server, REMOTE),
                text(server, LOCAL));
    }

    /** False when the server has no password or cannot be sealed: it is then not changed. */
    private static boolean seal(JsonObject server, String id) {
        if (!hasPassword(server))
            return false;
        // the vault reads the text back before it gives it out
        String sealed = LoginVaults.get().seal("login:" + id,
                new LoginVault.Logins(text(server, REMOTE), text(server, LOCAL), null));
        if (sealed == null)
            return false;
        server.remove(REMOTE);
        server.remove(LOCAL);
        server.addProperty(LOGIN_ID, id);
        server.addProperty(LOGIN_SEALED, sealed);
        return true;
    }

    /**
     * [text] with every password and password hash in it emptied, and the logins taken out of its addresses; also in a
     * server which is stored as a quoted string.
     */
    static String withoutPasswords(String text) {
        String result = Patterns.PASSWORD.matcher(text).replaceAll("$1\"\"");
        result = Patterns.QUOTED_PASSWORD.matcher(result).replaceAll("$1");
        return withoutLogins(Patterns.QUOTED_ADDRESS, withoutLogins(Patterns.ADDRESS, result));
    }

    private static String withoutLogins(Pattern field, String text) {
        Matcher matcher = field.matcher(text);
        StringBuffer result = new StringBuffer();
        while (matcher.find()) {
            String value = withoutUserInfo(matcher.group(3), "directory".equalsIgnoreCase(matcher.group(2)));
            matcher.appendReplacement(result, Matcher.quoteReplacement(matcher.group(1) + value));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    /**
     * A stored address without "user:password@" in front of it. A [folder] can have an "@" in its name, so there only
     * what has a password goes.
     */
    public static String withoutUserInfo(String value, boolean folder) {
        int at = value.lastIndexOf('@');
        if (at < 0)
            return value;
        Matcher scheme = SCHEME.matcher(value);
        int start = scheme.find() ? scheme.end() : 0;
        if (at < start || folder && value.substring(start, at).indexOf(':') < 0)
            return value;
        return value.substring(0, start) + value.substring(at + 1);
    }

    /** Takes the passwords out of the copies of damaged lists which older versions made. */
    private static void stripCopies(File backupDir) {
        File[] files = backupDir == null ? null : backupDir.listFiles();
        if (files == null)
            return;
        for (File file : files) {
            if (file.getName().startsWith("damaged_servers_") && file.getName().endsWith(".json"))
                strip(file);
        }
    }

    /** Replaced through a second file, so the copy is whole at every moment. */
    private static void strip(File file) {
        File next = new File(file.getPath() + ".tmp");
        try {
            byte[] bytes = new byte[(int) file.length()];
            try (FileInputStream in = new FileInputStream(file)) {
                int read = 0;
                while (read < bytes.length) {
                    int count = in.read(bytes, read, bytes.length - read);
                    if (count < 0)
                        return;
                    read += count;
                }
            }
            String stored = new String(bytes, StandardCharsets.UTF_8);
            String stripped = withoutPasswords(stored);
            if (stripped.equals(stored))
                return;
            try (FileOutputStream out = new FileOutputStream(next)) {
                out.write(stripped.getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            if (!next.renameTo(file))
                next.delete();
        } catch (IOException e) {
            next.delete();
        }
    }
}
