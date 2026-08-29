package com.awn.ratelimiter;

import com.awn.ratelimiter.bucket.TokenBucketFactory;
import com.awn.ratelimiter.config.RateLimitConfig;
import com.awn.ratelimiter.config.RateLimiterConfigService;
import com.awn.ratelimiter.config.RateLimiterProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimiterServiceTest {

    private RateLimiterConfigService configService;
    private RateLimiterService rateLimiterService;
    private SimpleMeterRegistry meterRegistry;

    @BeforeEach
    void setUp() {
        RateLimiterProperties properties = new RateLimiterProperties();
        properties.setDefaultCapacity(5);
        properties.setDefaultRefillTokens(5);
        properties.setDefaultRefillPeriod(Duration.ofMinutes(1));

        meterRegistry = new SimpleMeterRegistry();
        configService = new RateLimiterConfigService(properties, meterRegistry);
        rateLimiterService = new RateLimiterService(configService, new TokenBucketFactory(), meterRegistry);
        rateLimiterService.registerConfigChangeListener();
    }

    @Test
    void allowsRequestsUpToConfiguredLimitThenRejects() {
        configService.setLimit("customerA", new RateLimitConfig(3, 3, Duration.ofMinutes(1)));

        assertThat(rateLimiterService.allowRequest("customerA")).isTrue();
        assertThat(rateLimiterService.allowRequest("customerA")).isTrue();
        assertThat(rateLimiterService.allowRequest("customerA")).isTrue();
        assertThat(rateLimiterService.allowRequest("customerA")).isFalse();

        assertThat(counterValue("ratelimiter.requests.allowed", "customerA")).isEqualTo(3.0);
        assertThat(counterValue("ratelimiter.requests.rejected", "customerA")).isEqualTo(1.0);
    }

    @Test
    void tracksActiveBucketsGauge() {
        rateLimiterService.allowRequest("customerA");
        rateLimiterService.allowRequest("customerB");

        Double gaugeValue = meterRegistry.find("ratelimiter.buckets.active").gauge().value();

        assertThat(gaugeValue).isEqualTo(rateLimiterService.trackedClientCount());
        assertThat(gaugeValue).isEqualTo(2.0);
    }

    @Test
    void tracksEvictedBucketsCounter() {
        rateLimiterService.allowRequest("idle");
        long cutoff = System.nanoTime();

        rateLimiterService.evictIdleSince(cutoff);

        Double gaugeValue = meterRegistry.find("ratelimiter.buckets.evicted").gauge().value();
        assertThat(gaugeValue).isEqualTo(1.0);
    }

    private double counterValue(String metricName, String clientId) {
        return meterRegistry.find(metricName).tag("clientId", clientId).counter().count();
    }

    @Test
    void tracksDifferentClientsIndependently() {
        configService.setLimit("customerA", new RateLimitConfig(1, 1, Duration.ofMinutes(1)));
        configService.setLimit("customerB", new RateLimitConfig(1, 1, Duration.ofMinutes(1)));

        assertThat(rateLimiterService.allowRequest("customerA")).isTrue();
        assertThat(rateLimiterService.allowRequest("customerA")).isFalse();

        // customerB has its own independent bucket, unaffected by customerA's usage.
        assertThat(rateLimiterService.allowRequest("customerB")).isTrue();
    }

    @Test
    void fallsBackToDefaultLimitForUnconfiguredClient() {
        for (int i = 0; i < 5; i++) {
            assertThat(rateLimiterService.allowRequest("unconfiguredClient")).isTrue();
        }
        assertThat(rateLimiterService.allowRequest("unconfiguredClient")).isFalse();
    }

    @Test
    void changingConfigAtRuntimeRebuildsBucketWithNewLimit() {
        configService.setLimit("customerA", new RateLimitConfig(1, 1, Duration.ofMinutes(1)));
        assertThat(rateLimiterService.allowRequest("customerA")).isTrue();
        assertThat(rateLimiterService.allowRequest("customerA")).isFalse();

        configService.setLimit("customerA", new RateLimitConfig(2, 2, Duration.ofMinutes(1)));

        assertThat(rateLimiterService.allowRequest("customerA")).isTrue();
        assertThat(rateLimiterService.allowRequest("customerA")).isTrue();
        assertThat(rateLimiterService.allowRequest("customerA")).isFalse();
    }

    @Test
    void rejectsNullClientId() {
        assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> rateLimiterService.allowRequest(null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void evictIdleSinceRemovesOnlyStaleBuckets() {
        configService.setLimit("active", new RateLimitConfig(5, 5, Duration.ofMinutes(1)));
        configService.setLimit("idle", new RateLimitConfig(5, 5, Duration.ofMinutes(1)));

        rateLimiterService.allowRequest("idle");
        long cutoff = System.nanoTime();
        rateLimiterService.allowRequest("active");

        int evicted = rateLimiterService.evictIdleSince(cutoff);

        assertThat(evicted).isEqualTo(1);
        assertThat(rateLimiterService.trackedClientCount()).isEqualTo(1);
        // The active client's bucket survives, so it still enforces its remaining quota.
        for (int i = 0; i < 4; i++) {
            assertThat(rateLimiterService.allowRequest("active")).isTrue();
        }
        assertThat(rateLimiterService.allowRequest("active")).isFalse();
    }

    @Test
    void isThreadSafeUnderConcurrentAccessAcrossMultipleClients() throws InterruptedException {
        configService.setLimit("customerA", new RateLimitConfig(100, 100, Duration.ofMinutes(1)));

        int threadCount = 20;
        int attemptsPerThread = 50;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch latch = new CountDownLatch(threadCount);
        AtomicInteger allowedCount = new AtomicInteger();

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    for (int j = 0; j < attemptsPerThread; j++) {
                        if (rateLimiterService.allowRequest("customerA")) {
                            allowedCount.incrementAndGet();
                        }
                    }
                } finally {
                    latch.countDown();
                }
            });
        }

        assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        executor.shutdown();

        assertThat(allowedCount.get()).isEqualTo(100);
    }
}
