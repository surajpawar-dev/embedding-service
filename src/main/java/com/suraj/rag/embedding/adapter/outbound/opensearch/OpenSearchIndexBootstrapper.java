package com.suraj.rag.embedding.adapter.outbound.opensearch;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.suraj.rag.embedding.config.OpenSearchProperties;
import com.suraj.rag.embedding.exception.VectorStoreException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.opensearch.client.Request;
import org.opensearch.client.ResponseException;
import org.opensearch.client.RestClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "vector-store", name = "mode", havingValue = "opensearch")
public class OpenSearchIndexBootstrapper implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(OpenSearchIndexBootstrapper.class);

    private final RestClient restClient;
    private final OpenSearchProperties properties;
    private final ObjectMapper objectMapper;

    public OpenSearchIndexBootstrapper(
            RestClient restClient, OpenSearchProperties properties, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.bootstrap().enabled()) {
            return;
        }
        if (indexExists()) {
            return;
        }
        Request request =
                new Request(OpenSearchFields.PUT, "/" + properties.bootstrap().indexName());
        request.setJsonEntity(indexDefinition());
        try {
            restClient.performRequest(request);
            String indexName = properties.bootstrap().indexName();
            String readAlias = properties.readAlias();
            String writeAlias = properties.writeAlias();
            log.info(
                    "Created OpenSearch vector index {} with aliases {} and {}",
                    indexName,
                    readAlias,
                    writeAlias);
        } catch (IOException exception) {
            throw new VectorStoreException("Failed to create OpenSearch vector index", exception);
        }
    }

    private boolean indexExists() {
        // The low-level client returns (does not throw) a 404 for HEAD requests, so the status
        // code has to be checked explicitly.
        try {
            int status =
                    restClient
                            .performRequest(
                                    new Request("HEAD", "/" + properties.bootstrap().indexName()))
                            .getStatusLine()
                            .getStatusCode();
            if (status == 404) {
                return false;
            }
            if (status >= 200 && status < 300) {
                return true;
            }
            throw new VectorStoreException(
                    "Unexpected status " + status + " while checking the OpenSearch vector index");
        } catch (ResponseException exception) {
            if (exception.getResponse().getStatusLine().getStatusCode() == 404) {
                return false;
            }
            throw new VectorStoreException("Failed to check OpenSearch vector index", exception);
        } catch (IOException exception) {
            throw new VectorStoreException("Failed to check OpenSearch vector index", exception);
        }
    }

    private String indexDefinition() {
        try {
            ClassPathResource resource =
                    new ClassPathResource("opensearch/document_embeddings_768.json");
            ObjectNode definition =
                    (ObjectNode)
                            objectMapper.readTree(
                                    resource.getContentAsString(StandardCharsets.UTF_8));
            ObjectNode index =
                    (ObjectNode) definition.path("settings").path(OpenSearchFields.INDEX);
            OpenSearchProperties.Bootstrap bootstrap = properties.bootstrap();
            if (bootstrap.shards() != null) {
                index.put("number_of_shards", bootstrap.shards());
            }
            if (bootstrap.replicas() != null) {
                index.put("number_of_replicas", bootstrap.replicas());
            }
            if (bootstrap.refreshInterval() != null && !bootstrap.refreshInterval().isBlank()) {
                index.put("refresh_interval", bootstrap.refreshInterval());
            }
            ObjectNode aliases = definition.putObject("aliases");
            aliases.putObject(properties.readAlias());
            aliases.putObject(properties.writeAlias()).put("is_write_index", true);
            return objectMapper.writeValueAsString(definition);
        } catch (IOException exception) {
            throw new VectorStoreException("Failed to load OpenSearch index definition", exception);
        }
    }
}
