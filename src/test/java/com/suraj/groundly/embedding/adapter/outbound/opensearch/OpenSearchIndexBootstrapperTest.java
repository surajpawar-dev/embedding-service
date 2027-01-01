package com.suraj.groundly.embedding.adapter.outbound.opensearch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.embedding.config.OpenSearchProperties;
import org.junit.jupiter.api.Test;
import org.opensearch.client.RestClient;

class OpenSearchIndexBootstrapperTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void anOlderIndexGetsTheOwnerField() throws Exception {
        OpenSearchProperties properties =
                new OpenSearchProperties(
                        "http://localhost:9200",
                        "admin",
                        "admin",
                        "read",
                        "write",
                        null,
                        new OpenSearchProperties.Bootstrap(true, "index", 1, 0, null),
                        null);
        OpenSearchIndexBootstrapper bootstrapper =
                new OpenSearchIndexBootstrapper(mock(RestClient.class), properties, objectMapper);

        JsonNode mapping = objectMapper.readTree(bootstrapper.laterFieldsMapping());

        assertThat(mapping.path("properties").path("ownerId").path("type").asText())
                .isEqualTo("keyword");
    }
}
