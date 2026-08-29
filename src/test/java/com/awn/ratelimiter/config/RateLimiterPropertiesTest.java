package com.awn.ratelimiter.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = RateLimiterPropertiesTest.TestConfig.class)
class RateLimiterPropertiesTest {

    @Autowired
    private RateLimiterProperties properties;

    @Test
    void bindsDefaultsFromApplicationYml() {
        assertThat(properties.getDefaultCapacity()).isEqualTo(60);
        assertThat(properties.getDefaultRefillTokens()).isEqualTo(60);
        assertThat(properties.getDefaultRefillPeriod()).isEqualTo(Duration.ofMinutes(1));
        assertThat(properties.getBucketTtl()).isEqualTo(Duration.ofMinutes(10));
        assertThat(properties.getCleanupInterval()).isEqualTo(Duration.ofSeconds(60));
    }

    @Test
    void bindsPerClientOverridesFromApplicationYml() {
        assertThat(properties.getClients()).containsKeys("customerA", "customerB", "customerC");

        RateLimitConfig customerA = properties.getClients().get("customerA").toRateLimitConfig();
        assertThat(customerA.getCapacity()).isEqualTo(100);
        assertThat(customerA.getRefillTokens()).isEqualTo(100);
        assertThat(customerA.getRefillPeriod()).isEqualTo(Duration.ofMinutes(1));

        RateLimitConfig customerC = properties.getClients().get("customerC").toRateLimitConfig();
        assertThat(customerC.getCapacity()).isEqualTo(10);
        assertThat(customerC.getRefillPeriod()).isEqualTo(Duration.ofSeconds(1));
    }

    @Configuration
    @EnableConfigurationProperties(RateLimiterProperties.class)
    static class TestConfig {
    }
}
