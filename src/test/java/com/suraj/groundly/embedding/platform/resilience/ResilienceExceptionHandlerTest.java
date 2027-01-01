package com.suraj.groundly.embedding.platform.resilience;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

class ResilienceExceptionHandlerTest {

    @Test
    void openCircuitIsServiceUnavailableWithRetryAfter() {
        CircuitBreaker breaker = CircuitBreaker.ofDefaults("dependency");
        breaker.transitionToOpenState();
        CallNotPermittedException exception =
                CallNotPermittedException.createCallNotPermittedException(breaker);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/things");

        ResponseEntity<ProblemDetail> response =
                new ResilienceExceptionHandler().handleOpenCircuit(exception, request);

        assertThat(response.getStatusCode().value()).isEqualTo(503);
        assertThat(response.getHeaders().getFirst("Retry-After")).isEqualTo("30");
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getProperties())
                .containsEntry("code", "DEPENDENCY_UNAVAILABLE");
    }
}
