package com.suraj.rag.embedding.port.outbound;

import com.suraj.rag.embedding.domain.EmbeddingVector;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VectorStorePort {
    void upsertAll(List<EmbeddingVector> vectors);

    Optional<EmbeddingVector> findByChunkId(UUID chunkId);

    void deleteByChunkId(UUID chunkId);

    void deleteByDocumentIdAndModel(UUID documentId, String embeddingModel);

    List<ScoredEmbeddingVector> search(
            float[] queryEmbedding, int topK, List<UUID> documentIds, String embeddingModel);

    /** Full-text (BM25) search over chunk content, title and section. */
    List<ScoredEmbeddingVector> keywordSearch(
            String queryText, int topK, List<UUID> documentIds, String embeddingModel);

    /**
     * Keyword and vector search merged into one ranking. Scores are fusion scores, so they only
     * order the results and are not comparable with vector similarity.
     */
    List<ScoredEmbeddingVector> hybridSearch(
            String queryText,
            float[] queryEmbedding,
            int topK,
            List<UUID> documentIds,
            String embeddingModel);

    record ScoredEmbeddingVector(EmbeddingVector vector, double score) {}
}
