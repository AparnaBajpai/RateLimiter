package com.awn.ratelimiter.config;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimiterConfigServiceTest {

    private RateLimiterConfigService configService;
    private SimpleMeterRegistry meterRegistry;

    @BeforeEach
    void setUp() {
        RateLimiterProperties properties = new RateLimiterProperties();
        properties.setDefaultCapacity(60);
        properties.setDefaultRefillTokens(60);
        properties.setDefaultRefillPeriod(Duration.ofMinutes(1));

        Map<String, RateLimiterProperties.ClientLimit> clients = new LinkedHashMap<>();
        clients.put("customerA", clientLimit(100, 100, Duration.ofMinutes(1)));
        properties.setClients(clients);

        meterRegistry = new SimpleMeterRegistry();
        configService = new RateLimiterConfigService(properties, meterRegistry);
    }

    private static RateLimiterProperties.ClientLimit clientLimit(int capacity, int refillTokens, Duration period) {
        RateLimiterProperties.ClientLimit limit = new RateLimiterProperties.ClientLimit();
        limit.setCapacity(capacity);
        limit.setRefillTokens(refillTokens);
        limit.setRefillPeriod(period);
        return limit;
    }

    @Test
    void returnsSeededConfigForKnownClient() {
        RateLimitConfig config = configService.getConfig("customerA");

        assertThat(config.getCapacity()).isEqualTo(100);
        assertThat(config.getRefillTokens()).isEqualTo(100);
        assertThat(config.getRefillPeriod()).isEqualTo(Duration.ofMinutes(1));
    }

    @Test
    void fallsBackToDefaultConfigForUnknownClient() {
        RateLimitConfig config = configService.getConfig("unknownClient");

        assertThat(config).isEqualTo(configService.getDefaultConfig());
        assertThat(config.getCapacity()).isEqualTo(60);
    }

    @Test
    void setLimitOverridesConfigAtRuntime() {
        RateLimitConfig newConfig = new RateLimitConfig(10, 10, Duration.ofSeconds(1));

        configService.setLimit("customerA", newConfig);

        assertThat(configService.getConfig("customerA")).isEqualTo(newConfig);
    }

    @Test
    void removeLimitFallsBackToDefault() {
        configService.removeLimit("customerA");

        assertThat(configService.getConfig("customerA")).isEqualTo(configService.getDefaultConfig());
    }

    @Test
    void setLimitNotifiesRegisteredListener() {
        List<String> notified = new CopyOnWriteArrayList<>();
        configService.setOnConfigChanged(notified::add);

        configService.setLimit("customerB", new RateLimitConfig(5, 5, Duration.ofSeconds(1)));
        configService.removeLimit("customerB");

        assertThat(notified).containsExactly("customerB", "customerB");
    }

    @Test
    void setLimitRejectsNullConfig() {
        assertThat(org.assertj.core.api.Assertions.catchThrowable(() ->
                configService.setLimit("customerA", null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void setLimitAndRemoveLimitIncrementConfigUpdatesCounter() {
        configService.setLimit("customerB", new RateLimitConfig(5, 5, Duration.ofSeconds(1)));
        configService.removeLimit("customerB");

        double count = meterRegistry.find("ratelimiter.config.updates")
                .tag("clientId", "customerB").counter().count();
        assertThat(count).isEqualTo(2.0);
    }
}
