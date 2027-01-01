package com.suraj.groundly.embedding.adapter.outbound.opensearch;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.embedding.config.OpenSearchProperties;
import com.suraj.groundly.embedding.config.ResilienceNames;
import com.suraj.groundly.embedding.config.SearchProperties;
import com.suraj.groundly.embedding.domain.EmbeddingVector;
import com.suraj.groundly.embedding.domain.SearchFilter;
import com.suraj.groundly.embedding.exception.VectorStoreException;
import com.suraj.groundly.embedding.platform.aop.Monitored;
import com.suraj.groundly.embedding.port.outbound.VectorStorePort;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.apache.http.util.EntityUtils;
import org.opensearch.client.Request;
import org.opensearch.client.Response;
import org.opensearch.client.ResponseException;
import org.opensearch.client.RestClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@Monitored
@CircuitBreaker(name = ResilienceNames.OPEN_SEARCH)
@ConditionalOnProperty(prefix = "vector-store", name = "mode", havingValue = "opensearch")
public class OpenSearchVectorStoreAdapter implements VectorStorePort {

    private static final Logger log = LoggerFactory.getLogger(OpenSearchVectorStoreAdapter.class);
    private static final TypeReference<Map<String, Object>> METADATA_TYPE =
            new TypeReference<>() {};
    private static final Map<String, Object> SOURCE_WITHOUT_EMBEDDING =
            Map.of("excludes", List.of(OpenSearchFields.FIELD_EMBEDDING));

    private final RestClient restClient;
    private final OpenSearchProperties properties;
    private final ObjectMapper objectMapper;
    private final SearchProperties searchProperties;
    private final HybridSearchSupport hybridSearchSupport;

    public OpenSearchVectorStoreAdapter(
            RestClient restClient,
            OpenSearchProperties properties,
            ObjectMapper objectMapper,
            SearchProperties searchProperties,
            HybridSearchSupport hybridSearchSupport) {
        this.restClient = restClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.searchProperties = searchProperties;
        this.hybridSearchSupport = hybridSearchSupport;
    }

    @Override
    @Retry(name = ResilienceNames.OPEN_SEARCH)
    public void upsertAll(List<EmbeddingVector> vectors) {
        if (vectors.isEmpty()) {
            return;
        }
        int batchSize = Math.max(1, properties.bulk().batchSize());
        for (int start = 0; start < vectors.size(); start += batchSize) {
            boolean lastBatch = start + batchSize >= vectors.size();
            bulkIndex(
                    vectors.subList(start, Math.min(vectors.size(), start + batchSize)), lastBatch);
        }
    }

    /**
     * Sends one bulk request. The last batch waits for a refresh so the document is searchable as
     * soon as the embedding-created event is published.
     */
    private void bulkIndex(List<EmbeddingVector> vectors, boolean waitForRefresh) {
        StringBuilder payload = new StringBuilder();
        for (EmbeddingVector vector : vectors) {
            appendBulkLine(
                    payload,
                    Map.of(
                            OpenSearchFields.INDEX,
                            Map.of(
                                    "_index", properties.writeAlias(),
                                    "_id",
                                            documentId(
                                                    vector.documentId(),
                                                    vector.chunkId(),
                                                    vector.embeddingModel()))));
            appendBulkLine(payload, toDocument(vector, true));
        }
        Request request = new Request(OpenSearchFields.POST, "/_bulk");
        request.addParameter(OpenSearchFields.REFRESH, waitForRefresh ? "wait_for" : "false");
        request.setJsonEntity(payload.toString());
        try {
            Response response = restClient.performRequest(request);
            JsonNode body = objectMapper.readTree(EntityUtils.toString(response.getEntity()));
            if (body.path("errors").asBoolean(false)) {
                throw new VectorStoreException(
                        "OpenSearch bulk upsert reported item failures: " + firstBulkError(body));
            }
        } catch (IOException exception) {
            throw new VectorStoreException("Failed to upsert vectors into OpenSearch", exception);
        }
    }

    private String firstBulkError(JsonNode body) {
        for (JsonNode item : body.path("items")) {
            JsonNode error = item.path(OpenSearchFields.INDEX).path("error");
            if (!error.isMissingNode()) {
                return error.path("type").asText() + " - " + error.path("reason").asText();
            }
        }
        return "unknown";
    }

    @Override
    @Retry(name = ResilienceNames.OPEN_SEARCH)
    public Optional<EmbeddingVector> findByChunkId(UUID chunkId) {
        Map<String, Object> body =
                Map.of(
                        OpenSearchFields.SIZE,
                        1,
                        OpenSearchFields.QUERY,
                        Map.of(
                                OpenSearchFields.TERM,
                                Map.of(OpenSearchFields.FIELD_CHUNK_ID, chunkId.toString())));
        return executeSearch(body).stream().findFirst().map(SearchHit::vector);
    }

    @Override
    @Retry(name = ResilienceNames.OPEN_SEARCH)
    public void deleteByChunkId(UUID chunkId) {
        Map<String, Object> body =
                Map.of(
                        OpenSearchFields.QUERY,
                        Map.of(
                                OpenSearchFields.TERM,
                                Map.of(OpenSearchFields.FIELD_CHUNK_ID, chunkId.toString())));
        deleteByQuery(body, "Failed to delete vectors from OpenSearch");
    }

    @Override
    @Retry(name = ResilienceNames.OPEN_SEARCH)
    public void deleteByDocumentIdAndModel(UUID documentId, String embeddingModel) {
        Map<String, Object> body =
                Map.of(
                        OpenSearchFields.QUERY,
                        Map.of(
                                OpenSearchFields.BOOL,
                                Map.of(
                                        OpenSearchFields.FILTER,
                                        List.of(
                                                Map.of(
                                                        OpenSearchFields.TERM,
                                                        Map.of(
                                                                OpenSearchFields.FIELD_DOCUMENT_ID,
                                                                documentId.toString())),
                                                Map.of(
                                                        OpenSearchFields.TERM,
                                                        Map.of(
                                                                OpenSearchFields
                                                                        .FIELD_EMBEDDING_MODEL,
                                                                embeddingModel))))));
        deleteByQuery(body, "Failed to delete stale document vectors from OpenSearch");
    }

    @Override
    @Retry(name = ResilienceNames.OPEN_SEARCH)
    public void deleteByDocumentId(UUID documentId) {
        Map<String, Object> body =
                Map.of(
                        OpenSearchFields.QUERY,
                        Map.of(
                                OpenSearchFields.TERM,
                                Map.of(OpenSearchFields.FIELD_DOCUMENT_ID, documentId.toString())));
        deleteByQuery(body, "Failed to delete a deleted document's vectors from OpenSearch");
    }

    @Override
    @Retry(name = ResilienceNames.OPEN_SEARCH)
    public List<ScoredEmbeddingVector> search(
            float[] queryEmbedding, int topK, SearchFilter filter) {
        // The nearest-neighbour search is approximate, and with a document filter it can miss the
        // best passage when it only gathers topK candidates. Gathering the same number of
        // candidates as hybrid search, then returning the best topK, makes that far less likely.
        int candidates = Math.max(topK, searchProperties.hybrid().candidates());
        Map<String, Object> body =
                Map.of(
                        OpenSearchFields.SIZE,
                        topK,
                        OpenSearchFields.QUERY,
                        knnQuery(queryEmbedding, candidates, filter),
                        OpenSearchFields.SOURCE,
                        SOURCE_WITHOUT_EMBEDDING);
        return toScored(executeSearch(body));
    }

    @Override
    @Retry(name = ResilienceNames.OPEN_SEARCH)
    public List<ScoredEmbeddingVector> keywordSearch(
            String queryText, int topK, SearchFilter filter) {
        Map<String, Object> body =
                Map.of(
                        OpenSearchFields.SIZE,
                        topK,
                        OpenSearchFields.QUERY,
                        keywordQuery(queryText, filter),
                        OpenSearchFields.SOURCE,
                        SOURCE_WITHOUT_EMBEDDING);
        return toScored(executeSearch(body));
    }

    @Override
    @Retry(name = ResilienceNames.OPEN_SEARCH)
    public List<ScoredEmbeddingVector> hybridSearch(
            String queryText, float[] queryEmbedding, int topK, SearchFilter filter) {
        SearchProperties.Hybrid hybrid = searchProperties.hybrid();
        int candidates = Math.max(topK, hybrid.candidates());
        if (hybridSearchSupport.pipelineAvailable()) {
            try {
                return pipelineHybridSearch(queryText, queryEmbedding, topK, candidates, filter);
            } catch (ResponseException exception) {
                // A 4xx means the pipeline or the hybrid query is not usable on this cluster, so
                // this service stops trying it and merges the results itself from now on
                int status = exception.getResponse().getStatusLine().getStatusCode();
                if (status < 400 || status >= 500) {
                    throw new VectorStoreException("Hybrid search failed in OpenSearch", exception);
                }
                hybridSearchSupport.disablePipeline();
                log.warn(
                        "Hybrid search with pipeline {} failed ({}); merging results in this"
                                + " service from now on",
                        hybrid.pipelineName(),
                        status);
            } catch (IOException exception) {
                throw new VectorStoreException("Hybrid search failed in OpenSearch", exception);
            }
        }
        return ReciprocalRankFusion.fuse(
                List.of(
                        keywordSearch(queryText, candidates, filter),
                        search(queryEmbedding, candidates, filter)),
                hybrid.rankConstant(),
                topK);
    }

    private List<ScoredEmbeddingVector> pipelineHybridSearch(
            String queryText, float[] queryEmbedding, int topK, int candidates, SearchFilter filter)
            throws IOException {
        Map<String, Object> body =
                Map.of(
                        OpenSearchFields.SIZE,
                        candidates,
                        OpenSearchFields.QUERY,
                        Map.of(
                                "hybrid",
                                Map.of(
                                        "queries",
                                        List.of(
                                                keywordQuery(queryText, filter),
                                                knnQuery(queryEmbedding, candidates, filter)))),
                        OpenSearchFields.SOURCE,
                        SOURCE_WITHOUT_EMBEDDING);
        Request request =
                new Request(OpenSearchFields.POST, "/" + properties.readAlias() + "/_search");
        request.addParameter("search_pipeline", searchProperties.hybrid().pipelineName());
        request.setJsonEntity(toJson(body));
        List<ScoredEmbeddingVector> hits = toScored(parseHits(restClient.performRequest(request)));
        return hits.size() > topK ? hits.subList(0, topK) : hits;
    }

    private Map<String, Object> knnQuery(float[] queryEmbedding, int k, SearchFilter filter) {
        // The filter sits inside the knn clause so OpenSearch filters while it searches
        // (efficient filtering). As a post-filter it could drop every one of the k nearest
        // neighbours and return nothing for a document-scoped question.
        return Map.of(
                OpenSearchFields.KNN,
                Map.of(
                        OpenSearchFields.FIELD_EMBEDDING,
                        Map.of(
                                "vector",
                                toList(queryEmbedding),
                                "k",
                                k,
                                OpenSearchFields.FILTER,
                                Map.of(
                                        OpenSearchFields.BOOL,
                                        Map.of(OpenSearchFields.FILTER, filters(filter))))));
    }

    private Map<String, Object> keywordQuery(String queryText, SearchFilter filter) {
        return Map.of(
                OpenSearchFields.BOOL,
                Map.of(
                        OpenSearchFields.MUST,
                        List.of(
                                Map.of(
                                        "multi_match",
                                        Map.of(
                                                OpenSearchFields.QUERY,
                                                queryText,
                                                "fields",
                                                List.of(
                                                        OpenSearchFields.FIELD_CONTENT,
                                                        "title^2",
                                                        "section^1.5")))),
                        OpenSearchFields.FILTER,
                        filters(filter)));
    }

    /**
     * The caller's own documents, or, when teammates shared documents with them, those as well: a
     * chunk passes if either clause matches.
     */
    private static Map<String, Object> ownerClause(SearchFilter filter) {
        Map<String, Object> owned =
                Map.of(
                        OpenSearchFields.TERM,
                        Map.of(OpenSearchFields.FIELD_OWNER_ID, filter.ownerId()));
        if (filter.sharedDocumentIds().isEmpty()) {
            return owned;
        }
        Map<String, Object> shared =
                Map.of(
                        OpenSearchFields.TERMS,
                        Map.of(
                                OpenSearchFields.FIELD_DOCUMENT_ID,
                                filter.sharedDocumentIds().stream().map(UUID::toString).toList()));
        return Map.of(
                OpenSearchFields.BOOL,
                Map.of(
                        OpenSearchFields.SHOULD,
                        List.of(owned, shared),
                        OpenSearchFields.MINIMUM_SHOULD_MATCH,
                        1));
    }

    private List<Object> filters(SearchFilter filter) {
        List<Object> filters = new ArrayList<>();
        filters.add(
                Map.of(
                        OpenSearchFields.TERM,
                        Map.of(OpenSearchFields.FIELD_EMBEDDING_MODEL, filter.embeddingModel())));
        if (!filter.documentIds().isEmpty()) {
            filters.add(
                    Map.of(
                            OpenSearchFields.TERMS,
                            Map.of(
                                    OpenSearchFields.FIELD_DOCUMENT_ID,
                                    filter.documentIds().stream().map(UUID::toString).toList())));
        }
        if (filter.ownerId() != null) {
            filters.add(ownerClause(filter));
        }
        return filters;
    }

    private List<ScoredEmbeddingVector> toScored(List<SearchHit> hits) {
        return hits.stream()
                .map(hit -> new ScoredEmbeddingVector(hit.vector(), hit.score()))
                .toList();
    }

    private List<SearchHit> parseHits(Response response) throws IOException {
        JsonNode hits =
                objectMapper
                        .readTree(EntityUtils.toString(response.getEntity()))
                        .path(OpenSearchFields.HITS)
                        .path(OpenSearchFields.HITS);
        List<SearchHit> results = new ArrayList<>();
        for (JsonNode hit : hits) {
            results.add(
                    new SearchHit(
                            toVector(hit.path(OpenSearchFields.SOURCE)),
                            hit.path("_score").asDouble(0.0)));
        }
        return results;
    }

    private List<SearchHit> executeSearch(Map<String, Object> body) {
        Request request =
                new Request(OpenSearchFields.POST, "/" + properties.readAlias() + "/_search");
        request.setJsonEntity(toJson(body));
        try {
            return parseHits(restClient.performRequest(request));
        } catch (IOException exception) {
            throw new VectorStoreException("Failed to search vectors in OpenSearch", exception);
        }
    }

    private void deleteByQuery(Map<String, Object> body, String errorMessage) {
        Request request =
                new Request(
                        OpenSearchFields.POST, "/" + properties.writeAlias() + "/_delete_by_query");
        request.addParameter(OpenSearchFields.REFRESH, "true");
        request.addParameter("conflicts", "proceed");
        request.setJsonEntity(toJson(body));
        try {
            restClient.performRequest(request);
        } catch (IOException exception) {
            throw new VectorStoreException(errorMessage, exception);
        }
    }

    private Map<String, Object> toDocument(EmbeddingVector vector, boolean includeEmbedding) {
        Map<String, Object> document = new LinkedHashMap<>();
        document.put(OpenSearchFields.FIELD_EMBEDDING_ID, vector.embeddingId().toString());
        document.put(OpenSearchFields.FIELD_CHUNK_ID, vector.chunkId().toString());
        document.put(OpenSearchFields.FIELD_DOCUMENT_ID, vector.documentId().toString());
        document.put(OpenSearchFields.FIELD_OWNER_ID, vector.ownerId());
        document.put(OpenSearchFields.FIELD_CHUNK_ORDER, vector.chunkOrder());
        document.put(OpenSearchFields.FIELD_CONTENT, vector.content());
        if (includeEmbedding) {
            document.put(OpenSearchFields.FIELD_EMBEDDING, toList(vector.embedding()));
        }
        document.put(OpenSearchFields.FIELD_EMBEDDING_MODEL, vector.embeddingModel());
        document.put(OpenSearchFields.FIELD_EMBEDDING_DIMENSION, vector.embeddingDimension());
        document.put(OpenSearchFields.FIELD_PAGE_NUMBER, vector.pageNumber());
        document.put(OpenSearchFields.FIELD_SECTION, vector.section());
        document.put(OpenSearchFields.FIELD_TITLE, vector.title());
        document.put(OpenSearchFields.FIELD_LANGUAGE, vector.language());
        document.put(OpenSearchFields.FIELD_SOURCE, vector.source());
        document.put(
                OpenSearchFields.FIELD_PARENT_CHUNK_ID,
                vector.parentChunkId() == null ? null : vector.parentChunkId().toString());
        document.put(OpenSearchFields.FIELD_METADATA, vector.metadata());
        document.put(OpenSearchFields.FIELD_DOCUMENT_CHECKSUM, vector.documentChecksum());
        document.put(OpenSearchFields.FIELD_CHECKSUM, vector.checksum());
        document.put(OpenSearchFields.FIELD_CREATED_AT, vector.createdAt().toString());
        document.put("updatedAt", Instant.now().toString());
        return document;
    }

    private EmbeddingVector toVector(JsonNode source) {
        return new EmbeddingVector(
                uuid(source, OpenSearchFields.FIELD_EMBEDDING_ID),
                uuid(source, OpenSearchFields.FIELD_CHUNK_ID),
                uuid(source, OpenSearchFields.FIELD_DOCUMENT_ID),
                intOrNull(source, OpenSearchFields.FIELD_CHUNK_ORDER),
                textOrNull(source, OpenSearchFields.FIELD_CONTENT),
                vectorOrEmpty(source.path(OpenSearchFields.FIELD_EMBEDDING)),
                textOrNull(source, OpenSearchFields.FIELD_EMBEDDING_MODEL),
                source.path(OpenSearchFields.FIELD_EMBEDDING_DIMENSION).asInt(),
                intOrNull(source, OpenSearchFields.FIELD_PAGE_NUMBER),
                textOrNull(source, OpenSearchFields.FIELD_SECTION),
                textOrNull(source, OpenSearchFields.FIELD_TITLE),
                textOrNull(source, OpenSearchFields.FIELD_LANGUAGE),
                textOrNull(source, OpenSearchFields.FIELD_SOURCE),
                uuidOrNull(source, OpenSearchFields.FIELD_PARENT_CHUNK_ID),
                metadata(source.path(OpenSearchFields.FIELD_METADATA)),
                textOrNull(source, OpenSearchFields.FIELD_DOCUMENT_CHECKSUM),
                textOrNull(source, OpenSearchFields.FIELD_CHECKSUM),
                textOrNull(source, OpenSearchFields.FIELD_OWNER_ID),
                Instant.parse(
                        textOrDefault(
                                source,
                                OpenSearchFields.FIELD_CREATED_AT,
                                Instant.EPOCH.toString())));
    }

    private String documentId(UUID documentId, UUID chunkId, String embeddingModel) {
        return documentId + ":" + chunkId + ":" + embeddingModel;
    }

    private Map<String, Object> metadata(JsonNode node) {
        if (node.isMissingNode() || node.isNull()) {
            return Map.of();
        }
        return objectMapper.convertValue(node, METADATA_TYPE);
    }

    private void appendBulkLine(StringBuilder payload, Map<String, Object> line) {
        payload.append(toJson(line)).append('\n');
    }

    private String toJson(Map<String, Object> value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new VectorStoreException("Failed to serialize OpenSearch request", exception);
        }
    }

    private List<Float> toList(float[] vector) {
        List<Float> values = new ArrayList<>(vector.length);
        for (float value : vector) {
            values.add(value);
        }
        return values;
    }

    private float[] vectorOrEmpty(JsonNode node) {
        if (!node.isArray()) {
            return new float[0];
        }
        float[] vector = new float[node.size()];
        for (int i = 0; i < node.size(); i++) {
            vector[i] = (float) node.get(i).asDouble();
        }
        return vector;
    }

    private UUID uuid(JsonNode source, String field) {
        return UUID.fromString(source.path(field).asText());
    }

    private UUID uuidOrNull(JsonNode source, String field) {
        String value = textOrNull(source, field);
        return value == null ? null : UUID.fromString(value);
    }

    private Integer intOrNull(JsonNode source, String field) {
        return source.path(field).isNumber() ? source.path(field).asInt() : null;
    }

    private String textOrNull(JsonNode source, String field) {
        JsonNode value = source.path(field);
        return value.isMissingNode() || value.isNull() || value.asText().isBlank()
                ? null
                : value.asText();
    }

    private String textOrDefault(JsonNode source, String field, String defaultValue) {
        String value = textOrNull(source, field);
        return value == null ? defaultValue : value;
    }

    private record SearchHit(EmbeddingVector vector, double score) {}
}
