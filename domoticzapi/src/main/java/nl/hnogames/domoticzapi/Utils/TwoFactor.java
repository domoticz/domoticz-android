package nl.hnogames.domoticzapi.Utils;

/**
 * Rules of a login which also needs a code from an authenticator app. The code itself is only ever passed on to the
 * server: nothing here keeps it.
 */
public final class TwoFactor {
    private TwoFactor() {
    }

    /** What is known of a server: it needs no code, the app holds a session made with one, or it waits for one. */
    public enum State { NONE, SESSION, NEEDED }

    /** What to do with a failed request which would log in again. */
    public enum OnFailure { LOG_IN, SIGN_IN_NEEDED, PASS_ERROR }

    public enum CodeResult { SIGNED_IN, WRONG, UNREACHABLE }

    public interface SignInReceiver {
        void onResult(CodeResult result);
    }

    public interface Listener {
        /** A request of [serverName] failed for want of a code. [background] for an instance pinned to one server. */
        void onSignInNeeded(String serverName, boolean background);

        /** [serverName] no longer waits for a code: what asked for one can go. */
        default void onSettled(String serverName) {
        }

        /** A server refused a request while its saved password cannot be read. */
        default void onLoginUnreadable() {
        }
    }

    public static volatile Listener listener;

    /**
     * A login cannot succeed without the code, and it throws the session away. So a server which needs one is only
     * logged in to when it refused the session, never after another error, and not again while it waits for a code.
     */
    public static OnFailure onFailure(State state, boolean sessionRefused) {
        if (state == State.NONE) return OnFailure.LOG_IN;
        if (!sessionRefused) return OnFailure.PASS_ERROR;
        return state == State.SESSION ? OnFailure.LOG_IN : OnFailure.SIGN_IN_NEEDED;
    }

    /** Whether a login of the app's own start is left out, to keep the long session. */
    public static boolean keepsSession(State state, boolean hasCookie) {
        return state == State.SESSION && hasCookie;
    }

    /**
     * The state after a login without a code. An answer without a status says nothing. That the server has a second
     * factor is no reason to ask for the code, nor to stop waiting for one: only a refused request and a success are.
     */
    public static State afterLogin(State before, String status, boolean require2fa) {
        if (require2fa) return before;
        return "OK".equalsIgnoreCase(status) ? State.NONE : before;
    }

    /** The answer to a login with a code. */
    public static CodeResult judge(String status, boolean require2fa) {
        // a wrong code can be answered without any status
        return "OK".equalsIgnoreCase(status) && !require2fa ? CodeResult.SIGNED_IN : CodeResult.WRONG;
    }

    /** A login with a code which failed: refused by the server, or never answered. */
    public static CodeResult judgeError(Throwable error) {
        boolean answered = error != null && error.getMessage() != null && error.getMessage().startsWith("Failed:");
        return answered || RequestRules.isAuthFailure(error) ? CodeResult.WRONG : CodeResult.UNREACHABLE;
    }

    public static boolean isCode(String text) {
        return text != null && text.matches("[0-9]{6}");
    }
}
