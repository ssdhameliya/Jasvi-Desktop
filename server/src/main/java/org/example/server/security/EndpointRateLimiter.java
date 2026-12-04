package org.example.server.security;

import jakarta.servlet.http.HttpServletRequest;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bounded per-socket-IP sliding-window rate limiter for public and pre-authentication endpoints.
 */
public final class EndpointRateLimiter {
    private static final int MAX_BUCKETS = 4096;
    private static final Map<String, Bucket> BUCKETS = new ConcurrentHashMap<>();

    private record Bucket(long windowStartMs, AtomicInteger count) {}

    private EndpointRateLimiter() {}

    /**
     * Checks whether the caller's socket address is within the allowed quota for the given scope.
     * Deliberately uses {@code request.getRemoteAddr()} rather than untrusted proxy headers.
     */
    public static boolean allow(String scope, HttpServletRequest request, int maxRequests, long windowMs) {
        String ip = request == null || request.getRemoteAddr() == null || request.getRemoteAddr().isBlank()
                ? "loopback"
                : request.getRemoteAddr().trim();
        return allowKey(scope + "|" + ip, maxRequests, windowMs);
    }

    public static boolean allowKey(String key, int maxRequests, long windowMs) {
        long now = System.currentTimeMillis();
        if (BUCKETS.size() >= MAX_BUCKETS) {
            BUCKETS.entrySet().removeIf(e -> now - e.getValue().windowStartMs() >= windowMs);
            if (BUCKETS.size() >= MAX_BUCKETS) {
                var it = BUCKETS.keySet().iterator();
                int dropped = 0;
                while (it.hasNext() && dropped < 256) {
                    it.next();
                    it.remove();
                    dropped++;
                }
            }
        }
        Bucket updated = BUCKETS.compute(key, (k, existing) -> {
            if (existing == null || now - existing.windowStartMs() >= windowMs) {
                return new Bucket(now, new AtomicInteger(1));
            }
            existing.count().incrementAndGet();
            return existing;
        });
        return updated.count().get() <= maxRequests;
    }
}
