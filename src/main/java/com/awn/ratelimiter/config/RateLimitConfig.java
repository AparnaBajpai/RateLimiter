package com.awn.ratelimiter.config;

import java.time.Duration;
import java.util.Objects;

/**
 * Immutable rate-limit definition: how many tokens a bucket can hold, and how
 * many tokens are added back per refill period (e.g. 100 tokens / 1 minute,
 * or 10 tokens / 1 second).
 */
public final class RateLimitConfig {

    private final int capacity;
    private final int refillTokens;
    private final Duration refillPeriod;

    public RateLimitConfig(int capacity, int refillTokens, Duration refillPeriod) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("capacity must be positive: " + capacity);
        }
        if (refillTokens <= 0) {
            throw new IllegalArgumentException("refillTokens must be positive: " + refillTokens);
        }
        if (refillPeriod == null || refillPeriod.isZero() || refillPeriod.isNegative()) {
            throw new IllegalArgumentException("refillPeriod must be positive: " + refillPeriod);
        }
        this.capacity = capacity;
        this.refillTokens = refillTokens;
        this.refillPeriod = refillPeriod;
    }

    public int getCapacity() {
        return capacity;
    }

    public int getRefillTokens() {
        return refillTokens;
    }

    public Duration getRefillPeriod() {
        return refillPeriod;
    }

    /** Nanoseconds required to refill a single token, used by {@code TokenBucket}. */
    public double getNanosPerToken() {
        return refillPeriod.toNanos() / (double) refillTokens;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof RateLimitConfig)) {
            return false;
        }
        RateLimitConfig that = (RateLimitConfig) o;
        return capacity == that.capacity
                && refillTokens == that.refillTokens
                && refillPeriod.equals(that.refillPeriod);
    }

    @Override
    public int hashCode() {
        return Objects.hash(capacity, refillTokens, refillPeriod);
    }

    @Override
    public String toString() {
        return "RateLimitConfig{capacity=" + capacity
                + ", refillTokens=" + refillTokens
                + ", refillPeriod=" + refillPeriod + '}';
    }
}
