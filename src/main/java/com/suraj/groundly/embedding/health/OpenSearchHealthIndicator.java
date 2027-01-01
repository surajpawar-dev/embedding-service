package com.suraj.groundly.embedding.health;

import java.io.IOException;
import org.opensearch.client.Request;
import org.opensearch.client.RestClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

@Component
public class OpenSearchHealthIndicator implements HealthIndicator {

    private static final String ADAPTER = "adapter";

    private final ObjectProvider<RestClient> restClientProvider;

    public OpenSearchHealthIndicator(ObjectProvider<RestClient> restClientProvider) {
        this.restClientProvider = restClientProvider;
    }

    @Override
    public Health health() {
        RestClient restClient = restClientProvider.getIfAvailable();
        if (restClient == null) {
            return Health.up().withDetail(ADAPTER, "in-memory").build();
        }
        try {
            restClient.performRequest(new Request("HEAD", "/"));
            return Health.up().withDetail(ADAPTER, "opensearch").build();
        } catch (IOException exception) {
            return Health.down(exception).withDetail(ADAPTER, "opensearch").build();
        }
    }
}
