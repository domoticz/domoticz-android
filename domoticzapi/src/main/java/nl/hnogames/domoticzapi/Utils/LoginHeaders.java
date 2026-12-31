package nl.hnogames.domoticzapi.Utils;

import java.util.HashMap;
import java.util.Map;

/**
 * The one place which decides how a request says who is asking. Password: the session cookie, and Basic where the server
 * asked for it. Token: the token and nothing else, so it never becomes a password login.
 */
public final class LoginHeaders {
    private static final String AUTHORIZATION = "Authorization";
    private static final String COOKIE = "Cookie";

    public interface Encoder {
        String base64(byte[] bytes);
    }

    private final String username;
    private final String password;
    private final String token;
    private String reportsAs;
    private boolean keepsNoSession;
    private boolean noBasic;

    private LoginHeaders(String username, String password, String token) {
        this.username = username;
        this.password = password;
        this.token = token;
    }

    public static LoginHeaders password(String username, String password) {
        return new LoginHeaders(username, password, null);
    }

    public static LoginHeaders token(String token) {
        return new LoginHeaders(null, null, token);
    }

    /**
     * The requests tell {@link RequestUtil#connectionListener} whether {@code server} answered. Null, as before this
     * call, for requests which say nothing about the server in use.
     */
    public LoginHeaders reportingAs(String server) {
        reportsAs = server;
        return this;
    }

    /** For a login which only asks whether the password is right: its session cookie is not kept. */
    public LoginHeaders keepingNoSession() {
        keepsNoSession = true;
        return this;
    }

    /**
     * For a login whose password cannot be read: the session cookie only. A user name with an empty password could be
     * counted by the server as a failed login.
     */
    public LoginHeaders withoutBasic() {
        noBasic = true;
        return this;
    }

    String reportsAs() {
        return reportsAs;
    }

    private boolean usesToken() {
        return token != null;
    }

    /** Whether session cookies are sent and kept. */
    public boolean usesCookie() {
        return !usesToken() && !keepsNoSession;
    }

    /** Whether the app may log in with checkLogin. */
    public boolean mayLogIn() {
        return !usesToken();
    }

    public boolean sendsBasic(boolean basic) {
        return basic && !usesToken() && !noBasic;
    }

    /** Whether a failed request may be tried once more with Basic. */
    public boolean mayRetryWithBasic(boolean basicWasSent) {
        return !basicWasSent && !usesToken() && !noBasic;
    }

    /** Adds the headers of one request to [headers]. [cookie] is the stored session cookie, empty when there is none. */
    public Map<String, String> addTo(Map<String, String> headers, String cookie, boolean basic, Encoder encoder) {
        if (headers == null || headers.isEmpty()) headers = new HashMap<>();
        if (usesToken()) {
            headers.put(AUTHORIZATION, "Bearer " + token);
            return headers;
        }
        if (cookie != null && !cookie.isEmpty()) {
            String present = headers.get(COOKIE);
            headers.put(COOKIE, present == null ? cookie : cookie + "; " + present);
        }
        if (sendsBasic(basic) && username != null && !username.isEmpty())
            headers.put(AUTHORIZATION, "Basic " + encoder.base64((username + ":" + password).getBytes()));
        return headers;
    }

    @Override
    public String toString() {
        return "LoginHeaders(" + (usesToken() ? "token" : "password") + ")";
    }
}
