package com.awn.ratelimiter.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/** Binds {@code ratelimiter.alerts.*} thresholds used by {@code RateLimiterAlertMonitor}. */
@ConfigurationProperties(prefix = "ratelimiter.alerts")
public class RateLimiterAlertProperties {

    private double rejectionRateThreshold = 0.5;
    private long minRequestsForRejectionAlert = 20;
    private int maxTrackedClients = 10_000;
    private Duration checkInterval = Duration.ofSeconds(60);

    public double getRejectionRateThreshold() {
        return rejectionRateThreshold;
    }

    public void setRejectionRateThreshold(double rejectionRateThreshold) {
        this.rejectionRateThreshold = rejectionRateThreshold;
    }

    public long getMinRequestsForRejectionAlert() {
        return minRequestsForRejectionAlert;
    }

    public void setMinRequestsForRejectionAlert(long minRequestsForRejectionAlert) {
        this.minRequestsForRejectionAlert = minRequestsForRejectionAlert;
    }

    public int getMaxTrackedClients() {
        return maxTrackedClients;
    }

    public void setMaxTrackedClients(int maxTrackedClients) {
        this.maxTrackedClients = maxTrackedClients;
    }

    public Duration getCheckInterval() {
        return checkInterval;
    }

    public void setCheckInterval(Duration checkInterval) {
        this.checkInterval = checkInterval;
    }
}
