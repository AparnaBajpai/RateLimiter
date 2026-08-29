package com.awn.ratelimiter.eviction;

import com.awn.ratelimiter.RateLimiterService;
import com.awn.ratelimiter.bucket.TokenBucketFactory;
import com.awn.ratelimiter.config.RateLimitConfig;
import com.awn.ratelimiter.config.RateLimiterConfigService;
import com.awn.ratelimiter.config.RateLimiterProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class BucketEvictionTaskTest {

    private RateLimiterConfigService configService;
    private RateLimiterService rateLimiterService;
    private RateLimiterProperties properties;
    private BucketEvictionTask evictionTask;

    @BeforeEach
    void setUp() {
        properties = new RateLimiterProperties();
        properties.setDefaultCapacity(5);
        properties.setDefaultRefillTokens(5);
        properties.setDefaultRefillPeriod(Duration.ofMinutes(1));
        properties.setBucketTtl(Duration.ofMinutes(10));

        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        configService = new RateLimiterConfigService(properties, meterRegistry);
        rateLimiterService = new RateLimiterService(configService, new TokenBucketFactory(), meterRegistry);
        rateLimiterService.registerConfigChangeListener();
        evictionTask = new BucketEvictionTask(rateLimiterService, properties);
    }

    @Test
    void doesNotEvictRecentlyAccessedBuckets() {
        rateLimiterService.allowRequest("customerA");

        evictionTask.evictIdleBuckets();

        assertThat(rateLimiterService.trackedClientCount()).isEqualTo(1);
    }

    @Test
    void evictsBucketsIdleLongerThanConfiguredTtl() {
        properties.setBucketTtl(Duration.ofMillis(1));
        rateLimiterService.allowRequest("customerA");

        awaitAtLeast(Duration.ofMillis(5));
        evictionTask.evictIdleBuckets();

        assertThat(rateLimiterService.trackedClientCount()).isZero();
    }

    @Test
    void reclaimedMemoryAllowsClientToStartFreshAfterEviction() {
        configService.setLimit("customerA", new RateLimitConfig(1, 1, Duration.ofMinutes(1)));
        properties.setBucketTtl(Duration.ofMillis(1));

        assertThat(rateLimiterService.allowRequest("customerA")).isTrue();
        assertThat(rateLimiterService.allowRequest("customerA")).isFalse();

        awaitAtLeast(Duration.ofMillis(5));
        evictionTask.evictIdleBuckets();

        // Bucket was evicted and rebuilt from config on next access, so the
        // client's quota has effectively reset rather than leaking state forever.
        assertThat(rateLimiterService.allowRequest("customerA")).isTrue();
    }

    private static void awaitAtLeast(Duration duration) {
        try {
            Thread.sleep(duration.toMillis() + 1);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
