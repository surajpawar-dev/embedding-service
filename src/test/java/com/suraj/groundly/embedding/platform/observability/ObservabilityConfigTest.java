package com.suraj.groundly.embedding.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationPredicate;
import org.junit.jupiter.api.Test;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ObservabilityConfigTest {

    private final ObservationPredicate predicate = new ObservabilityConfig().skipActuatorRequests();

    @Test
    void actuatorRequestsAreNotObserved() {
        assertThat(predicate.test("http.server.requests", request("/actuator/prometheus")))
                .isFalse();
    }

    @Test
    void apiRequestsAreObserved() {
        assertThat(predicate.test("http.server.requests", request("/api/items"))).isTrue();
    }

    @Test
    void otherObservationsAreKept() {
        assertThat(predicate.test("groundly.work", new Observation.Context())).isTrue();
    }

    private static ServerRequestObservationContext request(String path) {
        return new ServerRequestObservationContext(
                new MockHttpServletRequest("GET", path), new MockHttpServletResponse());
    }
}
