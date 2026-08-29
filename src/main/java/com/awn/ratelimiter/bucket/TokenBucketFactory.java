package com.awn.ratelimiter.bucket;

import com.awn.ratelimiter.config.RateLimitConfig;
import org.springframework.stereotype.Component;

/** Creates {@link TokenBucket} instances from a {@link RateLimitConfig}. */
@Component
public class TokenBucketFactory {

    public TokenBucket create(RateLimitConfig config) {
        return new TokenBucket(config);
    }
}
