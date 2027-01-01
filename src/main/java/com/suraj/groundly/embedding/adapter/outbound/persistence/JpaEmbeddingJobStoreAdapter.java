package com.suraj.groundly.embedding.adapter.outbound.persistence;

import com.suraj.groundly.embedding.domain.ChunkEmbedding;
import com.suraj.groundly.embedding.domain.EmbeddingStatus;
import com.suraj.groundly.embedding.domain.NewJob;
import com.suraj.groundly.embedding.dto.DocumentEmbeddingResponse;
import com.suraj.groundly.embedding.dto.EmbeddingResponse;
import com.suraj.groundly.embedding.entity.EmbeddingJobEntity;
import com.suraj.groundly.embedding.entity.EmbeddingStatusEntity;
import com.suraj.groundly.embedding.platform.aop.Monitored;
import com.suraj.groundly.embedding.port.outbound.EmbeddingJobStorePort;
import com.suraj.groundly.embedding.repository.EmbeddingJobJpaRepository;
import com.suraj.groundly.embedding.repository.EmbeddingStatusJpaRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Monitored
@ConditionalOnProperty(prefix = "job-store", name = "mode", havingValue = "jpa")
public class JpaEmbeddingJobStoreAdapter implements EmbeddingJobStorePort {

    private final EmbeddingJobJpaRepository jobRepository;
    private final EmbeddingStatusJpaRepository statusRepository;

    public JpaEmbeddingJobStoreAdapter(
            EmbeddingJobJpaRepository jobRepository,
            EmbeddingStatusJpaRepository statusRepository) {
        this.jobRepository = jobRepository;
        this.statusRepository = statusRepository;
    }

    @Override
    public UUID createJob(NewJob newJob) {
        Instant now = Instant.now();
        EmbeddingJobEntity job = new EmbeddingJobEntity();
        job.setId(UUID.randomUUID());
        job.setDocumentId(newJob.documentId());
        job.setTotalChunks(newJob.totalChunks());
        job.setCompletedChunks(0);
        job.setFailedChunks(0);
        job.setEmbeddingModel(newJob.model());
        job.setEmbeddingDimension(newJob.dimension());
        job.setDocumentChecksum(newJob.documentChecksum());
        job.setStatus(EmbeddingStatus.RECEIVED);
        job.setCorrelationId(newJob.correlationId());
        job.setCreatedAt(now);
        job.setUpdatedAt(now);
        return jobRepository.save(job).getId();
    }

    @Override
    public void markChunk(ChunkEmbedding chunk) {
        Instant now = Instant.now();
        EmbeddingStatusEntity entity =
                statusRepository
                        .findFirstByChunkIdAndEmbeddingModelAndChecksum(
                                chunk.chunkId(), chunk.model(), chunk.checksum())
                        .orElseGet(
                                () -> {
                                    EmbeddingStatusEntity created = new EmbeddingStatusEntity();
                                    created.setId(UUID.randomUUID());
                                    created.setCreatedAt(now);
                                    created.setAttemptCount(0);
                                    return created;
                                });
        entity.setJobId(chunk.jobId());
        entity.setDocumentId(chunk.documentId());
        entity.setChunkId(chunk.chunkId());
        entity.setEmbeddingId(chunk.embeddingId());
        entity.setEmbeddingModel(chunk.model());
        entity.setEmbeddingDimension(chunk.dimension());
        entity.setChecksum(chunk.checksum());
        entity.setStatus(chunk.status());
        entity.setAttemptCount(entity.getAttemptCount() == null ? 1 : entity.getAttemptCount() + 1);
        entity.setUpdatedAt(now);
        if (chunk.status() == EmbeddingStatus.COMPLETED
                || chunk.status() == EmbeddingStatus.READY) {
            entity.setCompletedAt(now);
        }
        statusRepository.save(entity);
    }

    @Override
    public void completeJob(UUID jobId, EmbeddingStatus status) {
        jobRepository
                .findById(jobId)
                .ifPresent(
                        job -> {
                            job.setCompletedChunks(
                                    (int)
                                            statusRepository.countByDocumentIdAndStatus(
                                                    job.getDocumentId(),
                                                    EmbeddingStatus.COMPLETED));
                            job.setFailedChunks(
                                    (int)
                                            statusRepository.countByDocumentIdAndStatus(
                                                    job.getDocumentId(), EmbeddingStatus.FAILED));
                            job.setStatus(status);
                            job.setUpdatedAt(Instant.now());
                            job.setCompletedAt(Instant.now());
                            jobRepository.save(job);
                        });
    }

    @Override
    public void failJob(UUID jobId, String failureReason) {
        jobRepository
                .findById(jobId)
                .ifPresent(
                        job -> {
                            job.setFailedChunks(job.getTotalChunks());
                            job.setStatus(EmbeddingStatus.FAILED);
                            job.setUpdatedAt(Instant.now());
                            job.setCompletedAt(Instant.now());
                            jobRepository.save(job);
                        });
    }

    @Override
    public Optional<EmbeddingResponse> findByChunkId(UUID chunkId) {
        return statusRepository.findFirstByChunkId(chunkId).map(this::toEmbeddingResponse);
    }

    @Override
    public Optional<DocumentEmbeddingResponse> findLatestByDocumentId(UUID documentId) {
        return jobRepository
                .findFirstByDocumentIdOrderByCreatedAtDesc(documentId)
                .map(
                        job ->
                                new DocumentEmbeddingResponse(
                                        job.getId(),
                                        job.getDocumentId(),
                                        job.getTotalChunks(),
                                        job.getDocumentChecksum(),
                                        job.getEmbeddingModel(),
                                        job.getEmbeddingDimension(),
                                        job.getStatus(),
                                        job.getCreatedAt()));
    }

    @Override
    public long countByDocumentIdAndStatus(UUID documentId, EmbeddingStatus status) {
        return statusRepository.countByDocumentIdAndStatus(documentId, status);
    }

    @Override
    public long countByDocumentId(UUID documentId) {
        return statusRepository.countByDocumentId(documentId);
    }

    private EmbeddingResponse toEmbeddingResponse(EmbeddingStatusEntity entity) {
        return new EmbeddingResponse(
                entity.getJobId(),
                entity.getDocumentId(),
                entity.getChunkId(),
                entity.getEmbeddingId(),
                entity.getEmbeddingModel(),
                entity.getEmbeddingDimension(),
                entity.getStatus(),
                entity.getCreatedAt());
    }

    @Override
    @Transactional
    public void deleteByDocumentId(UUID documentId) {
        statusRepository.deleteByDocumentId(documentId);
        jobRepository.deleteByDocumentId(documentId);
    }
}
