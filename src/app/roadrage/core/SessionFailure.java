package app.roadrage.core;

/**
 * Remembers which camera session lost car spotting (RR-015). A failure from work that started in
 * an older session is ignored, so it can't stop a fresh game or show an old error over it.
 */
public final class SessionFailure {
    private boolean failed;
    private int failedSession;

    /**
     * Records a failure in work that started in session {@code s}, while {@code current} is the
     * session now. Returns true if it belongs to the current session.
     */
    public synchronized boolean record(int s, int current) {
        if (s != current) return false;
        failed = true;
        failedSession = s;
        return true;
    }

    /** True if session {@code s} has lost car spotting and should drop its frames. */
    public synchronized boolean blocks(int s) { return failed && failedSession == s; }

    /** Forgets the failure, for a retry. */
    public synchronized void clear() { failed = false; }
}
