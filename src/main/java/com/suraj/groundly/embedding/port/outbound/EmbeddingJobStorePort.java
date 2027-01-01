package com.suraj.groundly.embedding.port.outbound;

import com.suraj.groundly.embedding.domain.ChunkEmbedding;
import com.suraj.groundly.embedding.domain.EmbeddingStatus;
import com.suraj.groundly.embedding.domain.NewJob;
import com.suraj.groundly.embedding.dto.DocumentEmbeddingResponse;
import com.suraj.groundly.embedding.dto.EmbeddingResponse;
import java.util.Optional;
import java.util.UUID;

public interface EmbeddingJobStorePort {
    UUID createJob(NewJob job);

    void markChunk(ChunkEmbedding chunk);

    void completeJob(UUID jobId, EmbeddingStatus status);

    void failJob(UUID jobId, String failureReason);

    Optional<EmbeddingResponse> findByChunkId(UUID chunkId);

    Optional<DocumentEmbeddingResponse> findLatestByDocumentId(UUID documentId);

    long countByDocumentIdAndStatus(UUID documentId, EmbeddingStatus status);

    long countByDocumentId(UUID documentId);

    /** Removes a document's jobs and chunk records. */
    void deleteByDocumentId(UUID documentId);
}
