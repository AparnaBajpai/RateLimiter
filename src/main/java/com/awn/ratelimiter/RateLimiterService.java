package com.awn.ratelimiter;

import com.awn.ratelimiter.bucket.TokenBucket;
import com.awn.ratelimiter.bucket.TokenBucketFactory;
import com.awn.ratelimiter.config.RateLimiterConfigService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Facade over the rate-limiting subsystem: resolves each client's current
 * configuration, lazily creates/reuses a {@link TokenBucket} per client, and
 * delegates the allow/deny decision to it. Buckets are recreated on demand
 * when a client's configuration changes, and are subject to idle eviction
 * (see {@code BucketEvictionTask}) to bound memory usage.
 */
@Service
public class RateLimiterService implements RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RateLimiterService.class);

    private final RateLimiterConfigService configService;
    private final TokenBucketFactory bucketFactory;
    private final MeterRegistry meterRegistry;
    private final Map<String, TokenBucket> buckets = new ConcurrentHashMap<>();
    private final Map<String, Counter> allowedCounters = new ConcurrentHashMap<>();
    private final Map<String, Counter> rejectedCounters = new ConcurrentHashMap<>();
    private final AtomicLong evictedBucketCount = new AtomicLong();

    public RateLimiterService(RateLimiterConfigService configService,
                               TokenBucketFactory bucketFactory,
                               MeterRegistry meterRegistry) {
        this.configService = configService;
        this.bucketFactory = bucketFactory;
        this.meterRegistry = meterRegistry;
    }

    /**
     * Wires this service to invalidate a client's cached bucket whenever its
     * configuration changes, so the next {@link #allowRequest} rebuilds it
     * with the new limit. Called automatically by Spring; call manually when
     * constructing this service outside of a Spring context (e.g. in tests).
     */
    @PostConstruct
    public void registerConfigChangeListener() {
        configService.setOnConfigChanged(buckets::remove);
        Gauge.builder("ratelimiter.buckets.active", buckets, Map::size)
                .description("Number of clients currently tracked by the rate limiter")
                .register(meterRegistry);
        Gauge.builder("ratelimiter.buckets.evicted", evictedBucketCount, AtomicLong::get)
                .description("Cumulative count of buckets evicted for being idle")
                .register(meterRegistry);
    }

    @Override
    public boolean allowRequest(String clientId) {
        if (clientId == null) {
            throw new IllegalArgumentException("clientId must not be null");
        }
        TokenBucket bucket = buckets.computeIfAbsent(clientId, this::createBucket);
        boolean allowed = bucket.tryConsume();

        counterFor(allowed ? allowedCounters : rejectedCounters,
                allowed ? "ratelimiter.requests.allowed" : "ratelimiter.requests.rejected",
                clientId)
                .increment();

        if (allowed) {
            log.debug("Allowed request for client '{}'", clientId);
        } else {
            log.debug("Rejected request for client '{}': rate limit exceeded", clientId);
        }
        return allowed;
    }

    private Counter counterFor(Map<String, Counter> cache, String metricName, String clientId) {
        return cache.computeIfAbsent(clientId, id ->
                Counter.builder(metricName).tag("clientId", id).register(meterRegistry));
    }

    private TokenBucket createBucket(String clientId) {
        log.info("Creating rate-limit bucket for client '{}' with config {}",
                clientId, configService.getConfig(clientId));
        return bucketFactory.create(configService.getConfig(clientId));
    }

    /**
     * Removes every bucket last accessed before {@code idleSinceNanos} (per
     * {@link System#nanoTime()}), so memory usage stays proportional to
     * active clients rather than growing indefinitely. Used by the scheduled
     * eviction sweep; not part of the public {@link RateLimiter} contract.
     *
     * @return the number of buckets evicted
     */
    public int evictIdleSince(long idleSinceNanos) {
        int[] evicted = {0};
        buckets.entrySet().removeIf(entry -> {
            boolean isIdle = entry.getValue().getLastAccessNanos() < idleSinceNanos;
            if (isIdle) {
                evicted[0]++;
            }
            return isIdle;
        });
        if (evicted[0] > 0) {
            evictedBucketCount.addAndGet(evicted[0]);
        }
        return evicted[0];
    }

    /** Number of clients currently tracked; exposed for tests and monitoring. */
    public int trackedClientCount() {
        return buckets.size();
    }
}
