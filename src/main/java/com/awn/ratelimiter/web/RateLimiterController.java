package com.awn.ratelimiter.web;

import com.awn.ratelimiter.RateLimiter;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.Map;

/**
 * Demo entry point exposing {@link RateLimiter#allowRequest} over HTTP so the
 * service can be exercised with plain curl/browser requests. Not part of the
 * library's public contract; a real caller would invoke {@link RateLimiter}
 * directly from its own request-handling code (filter, interceptor, etc.).
 */
@RestController
public class RateLimiterController {

    private final RateLimiter rateLimiter;

    public RateLimiterController(RateLimiter rateLimiter) {
        this.rateLimiter = rateLimiter;
    }

    @GetMapping("/api/check")
    public ResponseEntity<Map<String, Object>> check(@RequestParam String clientId) {
        boolean allowed = rateLimiter.allowRequest(clientId);
        Map<String, Object> body = Collections.singletonMap("allowed", allowed);
        return allowed
                ? ResponseEntity.ok(body)
                : ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(body);
    }
}
