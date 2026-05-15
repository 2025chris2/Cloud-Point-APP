package com.example.pointcloud.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class EndpointRateLimiter {
    private final Map<String, Deque<Long>> buckets = new ConcurrentHashMap<>();

    public void check(String endpoint, String clientIp, String account, int maxHits, Duration window) {
        if (maxHits <= 0 || window == null || window.isZero() || window.isNegative()) {
            return;
        }

        String key = buildKey(endpoint, clientIp, account);
        long now = System.currentTimeMillis();
        long windowMs = window.toMillis();
        Deque<Long> bucket = buckets.computeIfAbsent(key, k -> new ArrayDeque<>());

        synchronized (bucket) {
            long threshold = now - windowMs;
            while (!bucket.isEmpty() && bucket.peekFirst() < threshold) {
                bucket.pollFirst();
            }

            if (bucket.size() >= maxHits) {
                long oldest = bucket.peekFirst() == null ? now : bucket.peekFirst();
                long retryAfterMs = windowMs - (now - oldest);
                throw new RateLimitExceededException("Too many requests, please retry later.", retryAfterMs);
            }

            bucket.addLast(now);
        }
    }

    public String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }

        String xForwardedFor = request.getHeader("X-Forwarded-For");
        if (xForwardedFor != null && !xForwardedFor.isBlank()) {
            String[] segments = xForwardedFor.split(",");
            if (segments.length > 0) {
                String candidate = segments[0].trim();
                if (!candidate.isBlank()) {
                    return candidate;
                }
            }
        }

        String xRealIp = request.getHeader("X-Real-IP");
        if (xRealIp != null && !xRealIp.isBlank()) {
            return xRealIp.trim();
        }

        String remoteAddr = request.getRemoteAddr();
        return (remoteAddr == null || remoteAddr.isBlank()) ? "unknown" : remoteAddr.trim();
    }

    private String buildKey(String endpoint, String clientIp, String account) {
        String normalizedEndpoint = (endpoint == null || endpoint.isBlank()) ? "unknown-endpoint" : endpoint.trim().toLowerCase();
        String normalizedIp = (clientIp == null || clientIp.isBlank()) ? "unknown-ip" : clientIp.trim().toLowerCase();
        String normalizedAccount = (account == null || account.isBlank()) ? "unknown-account" : account.trim().toLowerCase();
        return normalizedEndpoint + "|" + normalizedIp + "|" + normalizedAccount;
    }
}
