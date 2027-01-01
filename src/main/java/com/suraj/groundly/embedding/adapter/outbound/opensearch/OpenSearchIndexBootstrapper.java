package com.suraj.groundly.embedding.adapter.outbound.opensearch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.suraj.groundly.embedding.config.OpenSearchProperties;
import com.suraj.groundly.embedding.exception.VectorStoreException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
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
    private static final String DEFINITION_FILE = "opensearch/document_embeddings_768.json";
    private static final String MAPPING = "/_mapping";
    private static final String MAPPINGS = "mappings";
    private static final String MAPPING_PROPERTIES = "properties";

    /** Fields added after the first release; an older index gets them at startup. */
    private static final List<String> LATER_FIELDS = List.of(OpenSearchFields.FIELD_OWNER_ID);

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
            addLaterFields();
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

    /**
     * Adds fields that came after the index was first created. Adding a field to a mapping is
     * allowed on a live index; documents written before keep no value for it.
     */
    private void addLaterFields() {
        String indexName = properties.bootstrap().indexName();
        Request request = new Request(OpenSearchFields.PUT, "/" + indexName + MAPPING);
        request.setJsonEntity(laterFieldsMapping());
        try {
            restClient.performRequest(request);
            log.info("Checked the fields of OpenSearch vector index {}", indexName);
        } catch (IOException exception) {
            throw new VectorStoreException(
                    "Failed to update the OpenSearch vector index mapping", exception);
        }
    }

    String laterFieldsMapping() {
        ObjectNode fields = objectMapper.createObjectNode();
        JsonNode defined = definitionFile().path(MAPPINGS).path(MAPPING_PROPERTIES);
        LATER_FIELDS.forEach(field -> fields.set(field, defined.path(field)));
        ObjectNode mapping = objectMapper.createObjectNode();
        mapping.set(MAPPING_PROPERTIES, fields);
        return mapping.toString();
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

    private ObjectNode definitionFile() {
        try {
            ClassPathResource resource = new ClassPathResource(DEFINITION_FILE);
            return (ObjectNode)
                    objectMapper.readTree(resource.getContentAsString(StandardCharsets.UTF_8));
        } catch (IOException exception) {
            throw new VectorStoreException("Failed to load OpenSearch index definition", exception);
        }
    }

    private String indexDefinition() {
        try {
            ObjectNode definition = definitionFile();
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
