package de.duenndns.ssl;

/** When the user is asked, and how long the asking thread waits. No Android in here. */
public final class Question {
    private Question() {
    }

    /** Without anything which tells, as before: ask. */
    public static boolean mayAsk(Foreground foreground) {
        return foreground == null || foreground.isInFront();
    }

    /** The answer in [decision], once it is there; "abort" when none came within [millis]. */
    static int await(MTMDecision decision, long millis) {
        long end = System.nanoTime() + millis * 1_000_000L;
        synchronized (decision) {
            try {
                long left = millis;
                // an answer which came before this wait is not waited for
                while (decision.state == MTMDecision.DECISION_INVALID && left > 0) {
                    decision.wait(left);
                    left = (end - System.nanoTime()) / 1_000_000L;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return decision.state == MTMDecision.DECISION_INVALID ? MTMDecision.DECISION_ABORT : decision.state;
        }
    }
}
