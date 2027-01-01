package com.suraj.groundly.embedding.adapter.outbound;

import com.suraj.groundly.embedding.domain.ChunkEmbedding;
import com.suraj.groundly.embedding.domain.EmbeddingStatus;
import com.suraj.groundly.embedding.domain.NewJob;
import com.suraj.groundly.embedding.dto.DocumentEmbeddingResponse;
import com.suraj.groundly.embedding.dto.EmbeddingResponse;
import com.suraj.groundly.embedding.port.outbound.EmbeddingJobStorePort;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "job-store", name = "mode", havingValue = "in-memory")
public class InMemoryEmbeddingJobStoreAdapter implements EmbeddingJobStorePort {

    private final Map<UUID, EmbeddingResponse> responsesByChunkId = new ConcurrentHashMap<>();
    private final Map<UUID, DocumentEmbeddingResponse> jobsById = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> latestJobIdByDocumentId = new ConcurrentHashMap<>();
    private final Map<UUID, AtomicInteger> completedByJobId = new ConcurrentHashMap<>();
    private final Map<UUID, AtomicInteger> failedByJobId = new ConcurrentHashMap<>();

    @Override
    public UUID createJob(NewJob newJob) {
        UUID jobId = UUID.randomUUID();
        UUID documentId = newJob.documentId();
        jobsById.put(
                jobId,
                new DocumentEmbeddingResponse(
                        jobId,
                        documentId,
                        newJob.totalChunks(),
                        newJob.documentChecksum(),
                        newJob.model(),
                        newJob.dimension(),
                        EmbeddingStatus.RECEIVED,
                        Instant.now()));
        latestJobIdByDocumentId.put(documentId, jobId);
        completedByJobId.put(jobId, new AtomicInteger());
        failedByJobId.put(jobId, new AtomicInteger());
        return jobId;
    }

    @Override
    public void markChunk(ChunkEmbedding chunk) {
        responsesByChunkId.put(
                chunk.chunkId(),
                new EmbeddingResponse(
                        chunk.jobId(),
                        chunk.documentId(),
                        chunk.chunkId(),
                        chunk.embeddingId(),
                        chunk.model(),
                        chunk.dimension(),
                        chunk.status(),
                        Instant.now()));
        if (chunk.status() == EmbeddingStatus.COMPLETED
                || chunk.status() == EmbeddingStatus.READY) {
            completedByJobId.get(chunk.jobId()).incrementAndGet();
        } else if (chunk.status() == EmbeddingStatus.FAILED) {
            failedByJobId.get(chunk.jobId()).incrementAndGet();
        }
    }

    @Override
    public void completeJob(UUID jobId, EmbeddingStatus status) {
        jobsById.computeIfPresent(
                jobId,
                (id, existing) ->
                        new DocumentEmbeddingResponse(
                                id,
                                existing.documentId(),
                                existing.acceptedChunks(),
                                existing.documentChecksum(),
                                existing.embeddingModel(),
                                existing.embeddingDimension(),
                                status,
                                existing.createdAt()));
    }

    @Override
    public void failJob(UUID jobId, String failureReason) {
        completeJob(jobId, EmbeddingStatus.FAILED);
    }

    @Override
    public Optional<EmbeddingResponse> findByChunkId(UUID chunkId) {
        return Optional.ofNullable(responsesByChunkId.get(chunkId));
    }

    @Override
    public Optional<DocumentEmbeddingResponse> findLatestByDocumentId(UUID documentId) {
        return Optional.ofNullable(latestJobIdByDocumentId.get(documentId)).map(jobsById::get);
    }

    @Override
    public long countByDocumentIdAndStatus(UUID documentId, EmbeddingStatus status) {
        return responsesByChunkId.values().stream()
                .filter(response -> response.documentId().equals(documentId))
                .filter(response -> response.status() == status)
                .count();
    }

    @Override
    public long countByDocumentId(UUID documentId) {
        return responsesByChunkId.values().stream()
                .filter(response -> response.documentId().equals(documentId))
                .count();
    }

    @Override
    public void deleteByDocumentId(UUID documentId) {
        responsesByChunkId.values().removeIf(response -> response.documentId().equals(documentId));
        jobsById.values().removeIf(job -> job.documentId().equals(documentId));
        UUID latest = latestJobIdByDocumentId.remove(documentId);
        if (latest != null) {
            completedByJobId.remove(latest);
            failedByJobId.remove(latest);
        }
    }
}
