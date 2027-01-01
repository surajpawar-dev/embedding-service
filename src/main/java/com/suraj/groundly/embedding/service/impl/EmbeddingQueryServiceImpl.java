package com.suraj.groundly.embedding.service.impl;

import com.suraj.groundly.embedding.config.EmbeddingProperties;
import com.suraj.groundly.embedding.config.SearchProperties;
import com.suraj.groundly.embedding.domain.EmbeddingStatus;
import com.suraj.groundly.embedding.domain.EmbeddingStatusPolicy;
import com.suraj.groundly.embedding.domain.SearchFilter;
import com.suraj.groundly.embedding.domain.SearchMode;
import com.suraj.groundly.embedding.dto.EmbeddingResponse;
import com.suraj.groundly.embedding.dto.EmbeddingSearchMatch;
import com.suraj.groundly.embedding.dto.EmbeddingSearchRequest;
import com.suraj.groundly.embedding.dto.EmbeddingSearchResponse;
import com.suraj.groundly.embedding.dto.StatusResponse;
import com.suraj.groundly.embedding.metrics.EmbeddingMetrics;
import com.suraj.groundly.embedding.platform.security.Caller;
import com.suraj.groundly.embedding.port.inbound.QueryEmbeddingUseCase;
import com.suraj.groundly.embedding.port.inbound.SearchEmbeddingsUseCase;
import com.suraj.groundly.embedding.port.outbound.DocumentAccessPort;
import com.suraj.groundly.embedding.port.outbound.EmbeddingGeneratorPort;
import com.suraj.groundly.embedding.port.outbound.EmbeddingJobStorePort;
import com.suraj.groundly.embedding.port.outbound.QueryEmbeddingCachePort;
import com.suraj.groundly.embedding.port.outbound.VectorStorePort;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EmbeddingQueryServiceImpl implements QueryEmbeddingUseCase, SearchEmbeddingsUseCase {

    private final EmbeddingJobStorePort jobStorePort;
    private final EmbeddingStatusPolicy statusPolicy;
    private final EmbeddingGeneratorPort embeddingGeneratorPort;
    private final VectorStorePort vectorStorePort;
    private final EmbeddingProperties embeddingProperties;
    private final EmbeddingMetrics metrics;
    private final SearchProperties searchProperties;
    private final Caller caller;
    private final QueryEmbeddingCachePort queryEmbeddingCache;
    private final DocumentAccessPort documentAccess;

    public EmbeddingQueryServiceImpl(
            EmbeddingJobStorePort jobStorePort,
            EmbeddingStatusPolicy statusPolicy,
            EmbeddingGeneratorPort embeddingGeneratorPort,
            VectorStorePort vectorStorePort,
            EmbeddingProperties embeddingProperties,
            EmbeddingMetrics metrics,
            SearchProperties searchProperties,
            Caller caller,
            QueryEmbeddingCachePort queryEmbeddingCache,
            DocumentAccessPort documentAccess) {
        this.jobStorePort = jobStorePort;
        this.statusPolicy = statusPolicy;
        this.embeddingGeneratorPort = embeddingGeneratorPort;
        this.vectorStorePort = vectorStorePort;
        this.embeddingProperties = embeddingProperties;
        this.metrics = metrics;
        this.searchProperties = searchProperties;
        this.caller = caller;
        this.queryEmbeddingCache = queryEmbeddingCache;
        this.documentAccess = documentAccess;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<EmbeddingResponse> findByChunkId(UUID chunkId) {
        return jobStorePort.findByChunkId(chunkId);
    }

    @Override
    @Transactional(readOnly = true)
    public StatusResponse getDocumentStatus(UUID documentId) {
        long total = jobStorePort.countByDocumentId(documentId);
        long completed =
                jobStorePort.countByDocumentIdAndStatus(documentId, EmbeddingStatus.COMPLETED);
        long failed = jobStorePort.countByDocumentIdAndStatus(documentId, EmbeddingStatus.FAILED);
        EmbeddingStatus status =
                total == 0
                        ? jobStorePort
                                .findLatestByDocumentId(documentId)
                                .map(job -> statusPolicy.ofJobWithoutChunks(job.status()))
                                .orElse(EmbeddingStatus.PENDING)
                        : statusPolicy.aggregate(total, completed, failed);
        return new StatusResponse(documentId, total, completed, failed, status);
    }

    @Override
    @Transactional(readOnly = true)
    public EmbeddingSearchResponse search(EmbeddingSearchRequest request) {
        int topK = request.topK() == null ? 5 : request.topK();
        SearchMode mode = SearchMode.from(request.mode(), searchProperties.mode());
        String keywordQuery =
                request.keywordQuery() == null || request.keywordQuery().isBlank()
                        ? request.query()
                        : request.keywordQuery();
        SearchFilter filter = filter(request.documentIds());
        float[] queryEmbedding = queryEmbedding(request.query());
        return new EmbeddingSearchResponse(
                metrics
                        .recordVectorSearch(
                                () ->
                                        mode == SearchMode.HYBRID
                                                ? vectorStorePort.hybridSearch(
                                                        keywordQuery, queryEmbedding, topK, filter)
                                                : vectorStorePort.search(
                                                        queryEmbedding, topK, filter))
                        .stream()
                        .map(
                                match ->
                                        new EmbeddingSearchMatch(
                                                match.vector().documentId(),
                                                match.vector().chunkId(),
                                                match.vector().chunkOrder(),
                                                match.vector().content(),
                                                match.score(),
                                                metadata(match)))
                        .toList(),
                mode.name());
    }

    /**
     * A person searches their own documents. When the search names documents, those a teammate
     * shared with them through a collection are searched as well.
     */
    private SearchFilter filter(List<UUID> documentIds) {
        String owner = caller.ownerScope().orElse(null);
        List<UUID> shared =
                owner == null || documentIds == null || documentIds.isEmpty()
                        ? List.of()
                        : caller.personToken()
                                .map(token -> documentAccess.readableDocuments(documentIds, token))
                                .orElse(List.of());
        return new SearchFilter(documentIds, owner, embeddingProperties.model(), shared);
    }

    private Map<String, Object> metadata(VectorStorePort.ScoredEmbeddingVector match) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        putIfPresent(metadata, "pageNumber", match.vector().pageNumber());
        putIfPresent(metadata, "source", match.vector().source());
        putIfPresent(metadata, "language", match.vector().language());
        putIfPresent(metadata, "embeddingModel", match.vector().embeddingModel());
        putIfPresent(metadata, "documentChecksum", match.vector().documentChecksum());
        putIfPresent(metadata, "chunkChecksum", match.vector().checksum());
        return metadata;
    }

    private void putIfPresent(Map<String, Object> metadata, String key, Object value) {
        if (value != null) {
            metadata.put(key, value);
        }
    }

    private float[] queryEmbedding(String query) {
        String model = embeddingProperties.model();
        return queryEmbeddingCache
                .find(model, query)
                .orElseGet(
                        () -> {
                            float[] embedding =
                                    metrics.recordOllama(
                                                    () ->
                                                            embeddingGeneratorPort.embed(
                                                                    List.of(query), model))
                                            .getFirst();
                            queryEmbeddingCache.store(model, query, embedding);
                            return embedding;
                        });
    }
}
