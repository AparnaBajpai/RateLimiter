package com.awn.ratelimiter.eviction;

import com.awn.ratelimiter.RateLimiterService;
import com.awn.ratelimiter.config.RateLimiterProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Periodically sweeps {@link RateLimiterService}'s tracked buckets, removing
 * any client idle longer than {@code ratelimiter.bucket-ttl}. Bounds memory
 * usage so it stays proportional to active clients rather than every client
 * ever seen.
 */
@Component
public class BucketEvictionTask {

    private static final Logger log = LoggerFactory.getLogger(BucketEvictionTask.class);

    private final RateLimiterService rateLimiterService;
    private final RateLimiterProperties properties;

    public BucketEvictionTask(RateLimiterService rateLimiterService, RateLimiterProperties properties) {
        this.rateLimiterService = rateLimiterService;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${ratelimiter.cleanup-interval:PT60S}")
    public void evictIdleBuckets() {
        long idleSinceNanos = System.nanoTime() - properties.getBucketTtl().toNanos();
        int evicted = rateLimiterService.evictIdleSince(idleSinceNanos);
        if (evicted > 0) {
            log.info("Evicted {} idle rate-limit bucket(s); {} remaining", evicted,
                    rateLimiterService.trackedClientCount());
        }
    }
}
