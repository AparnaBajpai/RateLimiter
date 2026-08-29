package com.awn.ratelimiter.monitoring;

import com.awn.ratelimiter.RateLimiterService;
import com.awn.ratelimiter.config.RateLimiterAlertProperties;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Periodically inspects the rate limiter's own metrics and logs a WARN when
 * a threshold is breached, e.g. a client being rejected far more than it's
 * allowed, or the number of tracked clients growing unexpectedly large. This
 * is deliberately log-based rather than tied to a specific paging vendor:
 * any log-shipping/alerting system (Datadog, CloudWatch, ELK, ...) can be
 * configured to fire on these WARN lines without this module depending on it.
 */
@Component
public class RateLimiterAlertMonitor {

    private static final Logger log = LoggerFactory.getLogger(RateLimiterAlertMonitor.class);

    private final RateLimiterService rateLimiterService;
    private final MeterRegistry meterRegistry;
    private final RateLimiterAlertProperties alertProperties;
    private final Map<String, Snapshot> lastSnapshots = new ConcurrentHashMap<>();

    public RateLimiterAlertMonitor(RateLimiterService rateLimiterService,
                                    MeterRegistry meterRegistry,
                                    RateLimiterAlertProperties alertProperties) {
        this.rateLimiterService = rateLimiterService;
        this.meterRegistry = meterRegistry;
        this.alertProperties = alertProperties;
    }

    @Scheduled(fixedDelayString = "${ratelimiter.alerts.check-interval:PT60S}")
    public void checkThresholds() {
        checkRejectionRates();
        checkTrackedClientCount();
    }

    private void checkRejectionRates() {
        for (String clientId : distinctClientIds()) {
            double allowedTotal = counterValue("ratelimiter.requests.allowed", clientId);
            double rejectedTotal = counterValue("ratelimiter.requests.rejected", clientId);

            Snapshot previous = lastSnapshots.getOrDefault(clientId, Snapshot.ZERO);
            double allowedDelta = allowedTotal - previous.allowedTotal;
            double rejectedDelta = rejectedTotal - previous.rejectedTotal;
            lastSnapshots.put(clientId, new Snapshot(allowedTotal, rejectedTotal));

            double totalDelta = allowedDelta + rejectedDelta;
            if (totalDelta < alertProperties.getMinRequestsForRejectionAlert()) {
                continue;
            }

            double rejectionRate = rejectedDelta / totalDelta;
            if (rejectionRate > alertProperties.getRejectionRateThreshold()) {
                log.warn("ALERT: client '{}' rejection rate {} exceeded threshold {} " +
                                "({} rejected of {} requests since last check)",
                        clientId, format(rejectionRate), format(alertProperties.getRejectionRateThreshold()),
                        (long) rejectedDelta, (long) totalDelta);
            }
        }
    }

    private void checkTrackedClientCount() {
        int trackedClientCount = rateLimiterService.trackedClientCount();
        if (trackedClientCount > alertProperties.getMaxTrackedClients()) {
            log.warn("ALERT: tracked client count {} exceeded threshold {}",
                    trackedClientCount, alertProperties.getMaxTrackedClients());
        }
    }

    private Set<String> distinctClientIds() {
        Set<String> clientIds = new HashSet<>();
        collectClientIds("ratelimiter.requests.allowed", clientIds);
        collectClientIds("ratelimiter.requests.rejected", clientIds);
        return clientIds;
    }

    private void collectClientIds(String metricName, Set<String> target) {
        for (Meter meter : meterRegistry.find(metricName).meters()) {
            String clientId = meter.getId().getTag("clientId");
            if (clientId != null) {
                target.add(clientId);
            }
        }
    }

    private double counterValue(String metricName, String clientId) {
        Counter counter = meterRegistry.find(metricName).tag("clientId", clientId).counter();
        return counter != null ? counter.count() : 0.0;
    }

    private static String format(double value) {
        return String.format("%.2f", value);
    }

    private static final class Snapshot {
        static final Snapshot ZERO = new Snapshot(0.0, 0.0);

        final double allowedTotal;
        final double rejectedTotal;

        Snapshot(double allowedTotal, double rejectedTotal) {
            this.allowedTotal = allowedTotal;
            this.rejectedTotal = rejectedTotal;
        }
    }
}
