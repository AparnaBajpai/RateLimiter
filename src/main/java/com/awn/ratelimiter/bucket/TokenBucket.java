package com.awn.ratelimiter.bucket;

import com.awn.ratelimiter.config.RateLimitConfig;

import java.util.function.LongSupplier;

/**
 * Thread-safe token bucket: holds up to {@code capacity} tokens, refilling
 * lazily (on access) at the rate defined by its {@link RateLimitConfig}. No
 * background thread is needed for refilling since elapsed time is computed
 * on every {@link #tryConsume()} call.
 */
public class TokenBucket {

    private final RateLimitConfig config;
    private final LongSupplier nanoClock;

    private double availableTokens;
    private long lastRefillNanos;
    private volatile long lastAccessNanos;

    public TokenBucket(RateLimitConfig config) {
        this(config, System::nanoTime);
    }

    TokenBucket(RateLimitConfig config, LongSupplier nanoClock) {
        this.config = config;
        this.nanoClock = nanoClock;
        this.availableTokens = config.getCapacity();
        this.lastRefillNanos = nanoClock.getAsLong();
        this.lastAccessNanos = lastRefillNanos;
    }

    /**
     * Attempts to consume a single token. Refills the bucket based on
     * elapsed time first, then consumes a token if one is available.
     *
     * @return {@code true} if a token was consumed (request allowed),
     *         {@code false} if the bucket was empty (request rejected).
     */
    public synchronized boolean tryConsume() {
        long now = nanoClock.getAsLong();
        refill(now);
        lastAccessNanos = now;

        if (availableTokens >= 1.0) {
            availableTokens -= 1.0;
            return true;
        }
        return false;
    }

    private void refill(long now) {
        long elapsedNanos = now - lastRefillNanos;
        if (elapsedNanos <= 0) {
            return;
        }
        double tokensToAdd = elapsedNanos / config.getNanosPerToken();
        if (tokensToAdd > 0) {
            availableTokens = Math.min(config.getCapacity(), availableTokens + tokensToAdd);
            lastRefillNanos = now;
        }
    }

    /** Nanosecond timestamp (per the injected clock) of the last {@link #tryConsume()} call. */
    public long getLastAccessNanos() {
        return lastAccessNanos;
    }

    public RateLimitConfig getConfig() {
        return config;
    }
}
