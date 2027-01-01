package com.suraj.groundly.embedding.adapter.outbound.opensearch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.embedding.config.SearchProperties;
import com.suraj.groundly.embedding.domain.SearchMode;
import org.junit.jupiter.api.Test;
import org.opensearch.client.RestClient;

class OpenSearchSearchPipelineBootstrapperTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void rrfPipelineUsesScoreRanker() throws Exception {
        JsonNode pipeline = pipeline(SearchProperties.Technique.RRF);

        JsonNode combination =
                pipeline.path("phase_results_processors")
                        .get(0)
                        .path("score-ranker-processor")
                        .path("combination");
        assertThat(combination.path("technique").asText()).isEqualTo("rrf");
        assertThat(combination.path("rank_constant").asInt()).isEqualTo(60);
    }

    @Test
    void normalizationPipelineWeightsKeywordThenVector() throws Exception {
        JsonNode pipeline = pipeline(SearchProperties.Technique.NORMALIZATION);

        JsonNode weights =
                pipeline.path("phase_results_processors")
                        .get(0)
                        .path("normalization-processor")
                        .path("combination")
                        .path("parameters")
                        .path("weights");
        assertThat(weights.get(0).asDouble()).isEqualTo(0.3);
        assertThat(weights.get(1).asDouble()).isEqualTo(0.7);
    }

    private JsonNode pipeline(SearchProperties.Technique technique) throws Exception {
        SearchProperties.Hybrid hybrid =
                new SearchProperties.Hybrid(technique, "groundly-hybrid-search", 60, 0.3, 50);
        OpenSearchSearchPipelineBootstrapper bootstrapper =
                new OpenSearchSearchPipelineBootstrapper(
                        mock(RestClient.class),
                        new SearchProperties(SearchMode.HYBRID, hybrid),
                        objectMapper,
                        new HybridSearchSupport());
        return objectMapper.readTree(bootstrapper.pipelineDefinition(hybrid));
    }
}
