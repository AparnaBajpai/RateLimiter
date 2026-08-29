package com.awn.ratelimiter.monitoring;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.awn.ratelimiter.RateLimiterService;
import com.awn.ratelimiter.bucket.TokenBucketFactory;
import com.awn.ratelimiter.config.RateLimitConfig;
import com.awn.ratelimiter.config.RateLimiterAlertProperties;
import com.awn.ratelimiter.config.RateLimiterConfigService;
import com.awn.ratelimiter.config.RateLimiterProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimiterAlertMonitorTest {

    private RateLimiterConfigService configService;
    private RateLimiterService rateLimiterService;
    private RateLimiterAlertProperties alertProperties;
    private RateLimiterAlertMonitor alertMonitor;
    private ListAppender<ILoggingEvent> logAppender;

    @BeforeEach
    void setUp() {
        RateLimiterProperties properties = new RateLimiterProperties();
        properties.setDefaultCapacity(1000);
        properties.setDefaultRefillTokens(1000);
        properties.setDefaultRefillPeriod(Duration.ofMinutes(1));

        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        configService = new RateLimiterConfigService(properties, meterRegistry);
        rateLimiterService = new RateLimiterService(configService, new TokenBucketFactory(), meterRegistry);
        rateLimiterService.registerConfigChangeListener();

        alertProperties = new RateLimiterAlertProperties();
        alertProperties.setRejectionRateThreshold(0.5);
        alertProperties.setMinRequestsForRejectionAlert(5);
        alertProperties.setMaxTrackedClients(10_000);

        alertMonitor = new RateLimiterAlertMonitor(rateLimiterService, meterRegistry, alertProperties);

        logAppender = new ListAppender<>();
        logAppender.start();
        loggerFor(RateLimiterAlertMonitor.class).addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        loggerFor(RateLimiterAlertMonitor.class).detachAppender(logAppender);
    }

    @Test
    void logsWarnWhenClientRejectionRateExceedsThreshold() {
        configService.setLimit("noisyClient", new RateLimitConfig(2, 2, Duration.ofMinutes(1)));
        for (int i = 0; i < 10; i++) {
            rateLimiterService.allowRequest("noisyClient");
        }

        alertMonitor.checkThresholds();

        assertThat(warnMessages()).anyMatch(message ->
                message.contains("noisyClient") && message.contains("rejection rate"));
    }

    @Test
    void doesNotLogWarnWhenRejectionRateBelowThreshold() {
        configService.setLimit("healthyClient", new RateLimitConfig(1000, 1000, Duration.ofMinutes(1)));
        for (int i = 0; i < 10; i++) {
            rateLimiterService.allowRequest("healthyClient");
        }

        alertMonitor.checkThresholds();

        assertThat(warnMessages()).noneMatch(message -> message.contains("healthyClient"));
    }

    @Test
    void doesNotLogWarnWhenSampleSizeTooSmall() {
        configService.setLimit("lowVolumeClient", new RateLimitConfig(1, 1, Duration.ofMinutes(1)));
        rateLimiterService.allowRequest("lowVolumeClient");
        rateLimiterService.allowRequest("lowVolumeClient");

        alertMonitor.checkThresholds();

        assertThat(warnMessages()).noneMatch(message -> message.contains("lowVolumeClient"));
    }

    @Test
    void logsWarnWhenTrackedClientCountExceedsThreshold() {
        alertProperties.setMaxTrackedClients(1);
        rateLimiterService.allowRequest("clientOne");
        rateLimiterService.allowRequest("clientTwo");

        alertMonitor.checkThresholds();

        assertThat(warnMessages()).anyMatch(message -> message.contains("tracked client count"));
    }

    @Test
    void rejectionRateIsComputedAsDeltaSinceLastCheck() {
        configService.setLimit("recoveringClient", new RateLimitConfig(1000, 1000, Duration.ofMinutes(1)));
        configService.setLimit("burst", new RateLimitConfig(2, 2, Duration.ofMinutes(1)));
        for (int i = 0; i < 10; i++) {
            rateLimiterService.allowRequest("burst");
        }
        alertMonitor.checkThresholds();
        logAppender.list.clear();

        for (int i = 0; i < 10; i++) {
            rateLimiterService.allowRequest("recoveringClient");
        }
        alertMonitor.checkThresholds();

        assertThat(warnMessages()).noneMatch(message -> message.contains("burst"));
    }

    private List<String> warnMessages() {
        return logAppender.list.stream()
                .filter(event -> event.getLevel() == Level.WARN)
                .map(ILoggingEvent::getFormattedMessage)
                .collect(Collectors.toList());
    }

    private static Logger loggerFor(Class<?> type) {
        return (Logger) LoggerFactory.getLogger(type);
    }
}
