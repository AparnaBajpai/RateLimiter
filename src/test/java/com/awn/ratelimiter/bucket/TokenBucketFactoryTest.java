package com.awn.ratelimiter.bucket;

import com.awn.ratelimiter.config.RateLimitConfig;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class TokenBucketFactoryTest {

    @Test
    void createsBucketConfiguredWithGivenLimit() {
        RateLimitConfig config = new RateLimitConfig(10, 10, Duration.ofSeconds(1));
        TokenBucketFactory factory = new TokenBucketFactory();

        TokenBucket bucket = factory.create(config);

        assertThat(bucket.getConfig()).isEqualTo(config);
        for (int i = 0; i < 10; i++) {
            assertThat(bucket.tryConsume()).isTrue();
        }
        assertThat(bucket.tryConsume()).isFalse();
    }
}
