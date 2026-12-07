package kyu.campusgrade.server;

import java.util.concurrent.ConcurrentHashMap;

/** Remembers request IDs so a retried submitMark is applied once (at-most-once). */
public class RequestTracker {
    private static final int EVICT_THRESHOLD = 10_000;

    private final ConcurrentHashMap<String, Long> seen = new ConcurrentHashMap<>();
    private final long ttlMillis;

    public RequestTracker() { this(10 * 60 * 1000L); }
    public RequestTracker(long ttlMillis) { this.ttlMillis = ttlMillis; }

    /** @return true the first time this ID is seen, false for a duplicate. */
    public boolean firstTime(String requestId) {
        if (seen.size() > EVICT_THRESHOLD) evictOld();
        return seen.putIfAbsent(requestId, System.currentTimeMillis()) == null;
    }

    private void evictOld() {
        long cutoff = System.currentTimeMillis() - ttlMillis;
        seen.values().removeIf(t -> t < cutoff);
    }
}
