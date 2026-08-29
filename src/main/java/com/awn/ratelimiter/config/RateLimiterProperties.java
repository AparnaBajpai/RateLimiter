package com.awn.ratelimiter.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Binds {@code ratelimiter.*} settings from application.yml. Values here only
 * seed the initial state; {@link RateLimiterConfigService} remains mutable at
 * runtime via its own API.
 */
@ConfigurationProperties(prefix = "ratelimiter")
public class RateLimiterProperties {

    private int defaultCapacity = 60;
    private int defaultRefillTokens = 60;
    private Duration defaultRefillPeriod = Duration.ofMinutes(1);
    private Duration bucketTtl = Duration.ofMinutes(10);
    private Duration cleanupInterval = Duration.ofSeconds(60);
    private Map<String, ClientLimit> clients = new LinkedHashMap<>();

    public int getDefaultCapacity() {
        return defaultCapacity;
    }

    public void setDefaultCapacity(int defaultCapacity) {
        this.defaultCapacity = defaultCapacity;
    }

    public int getDefaultRefillTokens() {
        return defaultRefillTokens;
    }

    public void setDefaultRefillTokens(int defaultRefillTokens) {
        this.defaultRefillTokens = defaultRefillTokens;
    }

    public Duration getDefaultRefillPeriod() {
        return defaultRefillPeriod;
    }

    public void setDefaultRefillPeriod(Duration defaultRefillPeriod) {
        this.defaultRefillPeriod = defaultRefillPeriod;
    }

    public Duration getBucketTtl() {
        return bucketTtl;
    }

    public void setBucketTtl(Duration bucketTtl) {
        this.bucketTtl = bucketTtl;
    }

    public Duration getCleanupInterval() {
        return cleanupInterval;
    }

    public void setCleanupInterval(Duration cleanupInterval) {
        this.cleanupInterval = cleanupInterval;
    }

    public Map<String, ClientLimit> getClients() {
        return clients;
    }

    public void setClients(Map<String, ClientLimit> clients) {
        this.clients = clients;
    }

    public RateLimitConfig toDefaultConfig() {
        return new RateLimitConfig(defaultCapacity, defaultRefillTokens, defaultRefillPeriod);
    }

    /** Mutable per-client override, bindable by Spring; converted to an immutable {@link RateLimitConfig}. */
    public static class ClientLimit {

        private int capacity;
        private int refillTokens;
        private Duration refillPeriod;

        public int getCapacity() {
            return capacity;
        }

        public void setCapacity(int capacity) {
            this.capacity = capacity;
        }

        public int getRefillTokens() {
            return refillTokens;
        }

        public void setRefillTokens(int refillTokens) {
            this.refillTokens = refillTokens;
        }

        public Duration getRefillPeriod() {
            return refillPeriod;
        }

        public void setRefillPeriod(Duration refillPeriod) {
            this.refillPeriod = refillPeriod;
        }

        public RateLimitConfig toRateLimitConfig() {
            return new RateLimitConfig(capacity, refillTokens, refillPeriod);
        }
    }
}
