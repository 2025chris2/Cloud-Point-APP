package com.example.pointcloud.security;

public class RateLimitExceededException extends RuntimeException {
    private final long retryAfterMillis;

    public RateLimitExceededException(String message, long retryAfterMillis) {
        super(message);
        this.retryAfterMillis = Math.max(1000L, retryAfterMillis);
    }

    public long getRetryAfterMillis() {
        return retryAfterMillis;
    }

    public long getRetryAfterSeconds() {
        long seconds = retryAfterMillis / 1000L;
        return (retryAfterMillis % 1000L == 0L) ? Math.max(1L, seconds) : Math.max(1L, seconds + 1L);
    }
}
