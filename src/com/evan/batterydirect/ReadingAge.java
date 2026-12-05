package com.evan.batterydirect;

/** Age of the last successful reading, based on a monotonic clock. */
final class ReadingAge {
    static final long STALE_AFTER_MS = 35_000;

    static boolean fresh(long now, long receivedAt) {
        return now - receivedAt < STALE_AFTER_MS;
    }

    static String label(long now, long receivedAt) {
        long seconds = Math.max(0, now - receivedAt) / 1000;
        return seconds < 60 ? seconds + "s ago" : seconds / 60 + "m ago";
    }
}
