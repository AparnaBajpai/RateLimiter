package com.awn.ratelimiter.config;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Thread-safe store of per-client rate-limit configuration. Seeded at startup
 * from {@link RateLimiterProperties} and mutable afterwards via {@link
 * #setLimit} / {@link #removeLimit}, so limits can be changed without a
 * restart. Clients with no explicit override fall back to the default config.
 */
@Service
public class RateLimiterConfigService {

    private static final Logger log = LoggerFactory.getLogger(RateLimiterConfigService.class);

    private final RateLimitConfig defaultConfig;
    private final MeterRegistry meterRegistry;
    private final Map<String, RateLimitConfig> clientConfigs = new ConcurrentHashMap<>();
    private final Map<String, Counter> configUpdateCounters = new ConcurrentHashMap<>();
    private volatile Consumer<String> onConfigChanged = clientId -> { };

    public RateLimiterConfigService(RateLimiterProperties properties, MeterRegistry meterRegistry) {
        this.defaultConfig = properties.toDefaultConfig();
        this.meterRegistry = meterRegistry;
        properties.getClients().forEach((clientId, override) ->
                clientConfigs.put(clientId, override.toRateLimitConfig()));
    }

    public RateLimitConfig getDefaultConfig() {
        return defaultConfig;
    }

    public RateLimitConfig getConfig(String clientId) {
        return clientConfigs.getOrDefault(clientId, defaultConfig);
    }

    public void setLimit(String clientId, RateLimitConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("config must not be null");
        }
        RateLimitConfig previous = clientConfigs.put(clientId, config);
        log.info("Rate limit for client '{}' changed from {} to {}",
                clientId, previous != null ? previous : "<default>", config);
        configUpdateCounterFor(clientId).increment();
        onConfigChanged.accept(clientId);
    }

    public void removeLimit(String clientId) {
        RateLimitConfig previous = clientConfigs.remove(clientId);
        if (previous != null) {
            log.info("Rate limit override removed for client '{}'; reverting to default {}",
                    clientId, defaultConfig);
            configUpdateCounterFor(clientId).increment();
        }
        onConfigChanged.accept(clientId);
    }

    private Counter configUpdateCounterFor(String clientId) {
        return configUpdateCounters.computeIfAbsent(clientId, id ->
                Counter.builder("ratelimiter.config.updates").tag("clientId", id).register(meterRegistry));
    }

    /**
     * Registers a callback invoked whenever a client's config changes, so
     * dependent state (e.g. an already-built bucket) can be invalidated.
     */
    public void setOnConfigChanged(Consumer<String> listener) {
        this.onConfigChanged = listener != null ? listener : clientId -> { };
    }
}
