package nl.hnogames.domoticzapi.Utils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One login at a time per key: requests which fail while it runs wait for its answer. */
public final class LoginGate {
    public interface Waiter {
        /** @param error why the login failed, else null */
        void done(boolean needsCode, Exception error);
    }

    private static final Map<String, List<Waiter>> WAITING = new HashMap<>();

    private LoginGate() {
    }

    /** True when [waiter] is the first: its caller logs in and then calls {@link #release}. */
    public static synchronized boolean enter(String key, Waiter waiter) {
        List<Waiter> waiters = WAITING.get(key);
        boolean first = waiters == null;
        if (first) {
            waiters = new ArrayList<>();
            WAITING.put(key, waiters);
        }
        waiters.add(waiter);
        return first;
    }

    /** Answers everyone who waits for [key]; false when nobody does. */
    public static boolean release(String key, boolean needsCode, Exception error) {
        List<Waiter> waiters;
        synchronized (LoginGate.class) {
            waiters = WAITING.remove(key);
        }
        if (waiters == null) return false;
        // one which throws must not leave the others waiting; the first failure still surfaces
        RuntimeException thrown = null;
        for (Waiter waiter : waiters) {
            try {
                waiter.done(needsCode, error);
            } catch (RuntimeException e) {
                if (thrown == null) thrown = e;
                else thrown.addSuppressed(e);
            }
        }
        if (thrown != null) throw thrown;
        return true;
    }
}
