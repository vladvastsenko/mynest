package fi.vladi.mynest;

final class InterstitialWindow {
    private static final long TEN_MINUTES = 600_000L;
    static final long THIRTY_MINUTES = 1_800_000L;

    static boolean allows(long now, long latest, long previous) {
        return (latest < 0 || (now >= latest && now - latest >= TEN_MINUTES))
            && (previous < 0 || (now >= previous && now - previous >= THIRTY_MINUTES));
    }

    private int actions;
    private boolean completedSinceTransition;

    void completed() {
        actions = Math.min(2, actions + 1);
        completedSinceTransition = true;
    }

    boolean transition(long now, long latest, long previous) {
        boolean eligible = completedSinceTransition && actions >= 2 && allows(now, latest, previous);
        completedSinceTransition = false;
        return eligible;
    }

    void reset() {
        actions = 0;
        completedSinceTransition = false;
    }
}
