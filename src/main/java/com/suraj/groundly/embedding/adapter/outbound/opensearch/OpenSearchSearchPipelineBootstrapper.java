package com.suraj.groundly.embedding.adapter.outbound.opensearch;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.embedding.config.SearchProperties;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.opensearch.client.Request;
import org.opensearch.client.RestClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Creates (or updates) the search pipeline that merges keyword and vector scores for hybrid search.
 * If OpenSearch refuses the pipeline, for example because the version is too old for the chosen
 * technique, hybrid search falls back to merging the two result lists in this service.
 */
@Component
@ConditionalOnProperty(prefix = "vector-store", name = "mode", havingValue = "opensearch")
public class OpenSearchSearchPipelineBootstrapper implements ApplicationRunner {

    private static final Logger log =
            LoggerFactory.getLogger(OpenSearchSearchPipelineBootstrapper.class);

    private final RestClient restClient;
    private final SearchProperties properties;
    private final ObjectMapper objectMapper;
    private final HybridSearchSupport hybridSearchSupport;

    public OpenSearchSearchPipelineBootstrapper(
            RestClient restClient,
            SearchProperties properties,
            ObjectMapper objectMapper,
            HybridSearchSupport hybridSearchSupport) {
        this.restClient = restClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.hybridSearchSupport = hybridSearchSupport;
    }

    @Override
    public void run(ApplicationArguments args) {
        SearchProperties.Hybrid hybrid = properties.hybrid();
        if (hybrid.technique() == SearchProperties.Technique.CLIENT) {
            hybridSearchSupport.disablePipeline();
            return;
        }
        Request request =
                new Request(OpenSearchFields.PUT, "/_search/pipeline/" + hybrid.pipelineName());
        request.setJsonEntity(pipelineDefinition(hybrid));
        try {
            restClient.performRequest(request);
            hybridSearchSupport.enablePipeline();
            String pipelineName = hybrid.pipelineName();
            Object technique = hybrid.technique();
            log.info("Search pipeline {} is ready ({} technique)", pipelineName, technique);
        } catch (IOException exception) {
            hybridSearchSupport.disablePipeline();
            log.warn(
                    "Could not create search pipeline {}; hybrid search will merge results in"
                            + " this service instead. Reason: {}",
                    hybrid.pipelineName(),
                    exception.getMessage());
        }
    }

    String pipelineDefinition(SearchProperties.Hybrid hybrid) {
        Map<String, Object> processor =
                switch (hybrid.technique()) {
                    case RRF ->
                            Map.of(
                                    "score-ranker-processor",
                                    Map.of(
                                            OpenSearchFields.COMBINATION,
                                            Map.of(
                                                    OpenSearchFields.TECHNIQUE,
                                                    "rrf",
                                                    "rank_constant",
                                                    hybrid.rankConstant())));
                    case NORMALIZATION ->
                            Map.of(
                                    "normalization-processor",
                                    Map.of(
                                            "normalization",
                                            Map.of(OpenSearchFields.TECHNIQUE, "min_max"),
                                            OpenSearchFields.COMBINATION,
                                            Map.of(
                                                    OpenSearchFields.TECHNIQUE,
                                                    "arithmetic_mean",
                                                    "parameters",
                                                    Map.of(
                                                            "weights",
                                                            List.of(
                                                                    hybrid.keywordWeight(),
                                                                    1.0
                                                                            - hybrid
                                                                                    .keywordWeight())))));
                    case CLIENT -> throw new IllegalStateException("No pipeline for CLIENT");
                };
        try {
            return objectMapper.writeValueAsString(
                    Map.of(
                            "description",
                            "Merges keyword and vector scores for hybrid document search",
                            "phase_results_processors",
                            List.of(processor)));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Failed to serialize search pipeline", exception);
        }
    }
}
