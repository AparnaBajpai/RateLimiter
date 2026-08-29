package com.awn.ratelimiter.web;

import com.awn.ratelimiter.RateLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RateLimiterControllerTest {

    private final RateLimiter rateLimiter = mock(RateLimiter.class);
    private final RateLimiterController controller = new RateLimiterController(rateLimiter);

    @Test
    void returns200WhenRequestIsAllowed() {
        when(rateLimiter.allowRequest("customerA")).thenReturn(true);

        ResponseEntity<Map<String, Object>> response = controller.check("customerA");

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).containsEntry("allowed", true);
    }

    @Test
    void returns429WhenRequestIsRejected() {
        when(rateLimiter.allowRequest("customerA")).thenReturn(false);

        ResponseEntity<Map<String, Object>> response = controller.check("customerA");

        assertThat(response.getStatusCode().value()).isEqualTo(429);
        assertThat(response.getBody()).containsEntry("allowed", false);
    }
}
