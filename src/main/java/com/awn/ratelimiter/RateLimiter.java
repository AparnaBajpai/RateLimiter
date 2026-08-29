package com.awn.ratelimiter;

/** Public contract for checking whether a client's request is within its configured rate limit. */
public interface RateLimiter {

    /**
     * @param clientId identifies the caller whose limit should be checked
     * @return {@code true} if the request is allowed, {@code false} if the client has exceeded its limit
     */
    boolean allowRequest(String clientId);
}
