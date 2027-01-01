package com.suraj.groundly.embedding.port.outbound;

import com.suraj.groundly.embedding.domain.EmbeddingVector;
import com.suraj.groundly.embedding.domain.SearchFilter;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VectorStorePort {
    void upsertAll(List<EmbeddingVector> vectors);

    Optional<EmbeddingVector> findByChunkId(UUID chunkId);

    void deleteByChunkId(UUID chunkId);

    void deleteByDocumentIdAndModel(UUID documentId, String embeddingModel);

    /** Removes every vector of a document, whatever model made it. */
    void deleteByDocumentId(UUID documentId);

    List<ScoredEmbeddingVector> search(float[] queryEmbedding, int topK, SearchFilter filter);

    /** Full-text (BM25) search over chunk content, title and section. */
    List<ScoredEmbeddingVector> keywordSearch(String queryText, int topK, SearchFilter filter);

    /**
     * Keyword and vector search merged into one ranking. Scores are fusion scores, so they only
     * order the results and are not comparable with vector similarity.
     */
    List<ScoredEmbeddingVector> hybridSearch(
            String queryText, float[] queryEmbedding, int topK, SearchFilter filter);

    record ScoredEmbeddingVector(EmbeddingVector vector, double score) {}
}
