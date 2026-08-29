package com.awn.ratelimiter.bucket;

import com.awn.ratelimiter.config.RateLimitConfig;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class TokenBucketTest {

    @Test
    void allowsRequestsUpToCapacityThenRejects() {
        RateLimitConfig config = new RateLimitConfig(3, 3, Duration.ofMinutes(1));
        AtomicLong clock = new AtomicLong(0);
        TokenBucket bucket = new TokenBucket(config, clock::get);

        assertThat(bucket.tryConsume()).isTrue();
        assertThat(bucket.tryConsume()).isTrue();
        assertThat(bucket.tryConsume()).isTrue();
        assertThat(bucket.tryConsume()).isFalse();
    }

    @Test
    void refillsTokensAsTimeElapses() {
        RateLimitConfig config = new RateLimitConfig(10, 10, Duration.ofSeconds(1));
        AtomicLong clock = new AtomicLong(0);
        TokenBucket bucket = new TokenBucket(config, clock::get);

        for (int i = 0; i < 10; i++) {
            assertThat(bucket.tryConsume()).isTrue();
        }
        assertThat(bucket.tryConsume()).isFalse();

        // Advance clock by half the refill period -> expect ~5 tokens back.
        clock.addAndGet(Duration.ofMillis(500).toNanos());

        int allowed = 0;
        for (int i = 0; i < 10; i++) {
            if (bucket.tryConsume()) {
                allowed++;
            }
        }
        assertThat(allowed).isEqualTo(5);
    }

    @Test
    void neverExceedsCapacityEvenAfterLongIdlePeriod() {
        RateLimitConfig config = new RateLimitConfig(5, 5, Duration.ofSeconds(1));
        AtomicLong clock = new AtomicLong(0);
        TokenBucket bucket = new TokenBucket(config, clock::get);

        bucket.tryConsume();
        clock.addAndGet(Duration.ofHours(1).toNanos());

        int allowed = 0;
        for (int i = 0; i < 10; i++) {
            if (bucket.tryConsume()) {
                allowed++;
            }
        }
        assertThat(allowed).isEqualTo(5);
    }

    @Test
    void tracksLastAccessTimeUsingInjectedClock() {
        RateLimitConfig config = new RateLimitConfig(5, 5, Duration.ofSeconds(1));
        AtomicLong clock = new AtomicLong(1000);
        TokenBucket bucket = new TokenBucket(config, clock::get);

        bucket.tryConsume();

        assertThat(bucket.getLastAccessNanos()).isEqualTo(1000);
    }

    @Test
    void isThreadSafeUnderConcurrentAccess() throws InterruptedException {
        int capacity = 100;
        RateLimitConfig config = new RateLimitConfig(capacity, capacity, Duration.ofMinutes(1));
        TokenBucket bucket = new TokenBucket(config);

        int threadCount = 20;
        int attemptsPerThread = 50;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch latch = new CountDownLatch(threadCount);
        AtomicInteger allowedCount = new AtomicInteger();

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    for (int j = 0; j < attemptsPerThread; j++) {
                        if (bucket.tryConsume()) {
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

        // Only `capacity` tokens were available up front; no more than that
        // should have been allowed within this short, effectively-no-refill window.
        assertThat(allowedCount.get()).isLessThanOrEqualTo(capacity);
        assertThat(allowedCount.get()).isGreaterThan(0);
    }
}
