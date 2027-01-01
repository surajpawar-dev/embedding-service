package com.suraj.groundly.embedding.service.impl;

import com.suraj.groundly.embedding.config.EmbeddingProperties;
import com.suraj.groundly.embedding.domain.AuditAction;
import com.suraj.groundly.embedding.domain.AuditEntry;
import com.suraj.groundly.embedding.domain.CompletedJob;
import com.suraj.groundly.embedding.domain.EmbeddingStatus;
import com.suraj.groundly.embedding.domain.FailureEntry;
import com.suraj.groundly.embedding.domain.FailureStage;
import com.suraj.groundly.embedding.domain.NewJob;
import com.suraj.groundly.embedding.exception.ErrorCode;
import com.suraj.groundly.embedding.mapper.EmbeddingEventMapper;
import com.suraj.groundly.embedding.metrics.EmbeddingMetrics;
import com.suraj.groundly.embedding.platform.error.ApplicationException;
import com.suraj.groundly.embedding.port.outbound.EmbeddingJobStorePort;
import com.suraj.groundly.embedding.port.outbound.EventPublisherPort;
import com.suraj.groundly.embedding.port.outbound.OperationalLogPort;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Records the life of an embedding job: the job row, the audit trail, the failure log, the metrics
 * and the embedding-created event. Finishing a job and queueing its event happen in one
 * transaction, so the event is never lost when the job is saved and never sent when it is not.
 */
@Component
public class EmbeddingJobTracker {

    private static final String JOB_ACCEPTED = "Embedding job accepted";
    private static final String JOB_COMPLETED = "Embedding job completed";

    private final EmbeddingJobStorePort jobStorePort;
    private final OperationalLogPort operationalLogPort;
    private final EventPublisherPort eventPublisherPort;
    private final EmbeddingEventMapper eventMapper;
    private final EmbeddingMetrics metrics;
    private final EmbeddingProperties embeddingProperties;
    private final TransactionOperations transactions;

    public EmbeddingJobTracker(
            EmbeddingJobStorePort jobStorePort,
            OperationalLogPort operationalLogPort,
            EventPublisherPort eventPublisherPort,
            EmbeddingEventMapper eventMapper,
            EmbeddingMetrics metrics,
            EmbeddingProperties embeddingProperties,
            ObjectProvider<TransactionOperations> transactions) {
        this.jobStorePort = jobStorePort;
        this.operationalLogPort = operationalLogPort;
        this.eventPublisherPort = eventPublisherPort;
        this.eventMapper = eventMapper;
        this.metrics = metrics;
        this.embeddingProperties = embeddingProperties;
        // the in-memory job store runs without a database, so there may be no transactions
        this.transactions = transactions.getIfAvailable(TransactionOperations::withoutTransaction);
    }

    public UUID start(
            UUID documentId,
            int chunkCount,
            String model,
            String documentChecksum,
            String correlationId) {
        UUID jobId =
                jobStorePort.createJob(
                        new NewJob(
                                documentId,
                                chunkCount,
                                model,
                                embeddingProperties.dimension(),
                                documentChecksum,
                                correlationId));
        operationalLogPort.audit(
                new AuditEntry(
                        jobId,
                        documentId,
                        AuditAction.JOB_RECEIVED,
                        null,
                        EmbeddingStatus.RECEIVED,
                        JOB_ACCEPTED,
                        correlationId));
        return jobId;
    }

    public void succeed(CompletedJob job) {
        transactions.executeWithoutResult(status -> finish(job));
        metrics.incrementProcessed(job.chunkIds().size());
        metrics.incrementJobsCompleted();
    }

    private void finish(CompletedJob job) {
        jobStorePort.completeJob(job.jobId(), EmbeddingStatus.READY);
        operationalLogPort.audit(
                new AuditEntry(
                        job.jobId(),
                        job.documentId(),
                        AuditAction.JOB_READY,
                        EmbeddingStatus.RECEIVED,
                        EmbeddingStatus.READY,
                        JOB_COMPLETED,
                        job.correlationId()));
        eventPublisherPort.publish(eventMapper.toCreatedEvent(job));
    }

    public void fail(
            UUID jobId,
            UUID documentId,
            int chunkCount,
            RuntimeException exception,
            String correlationId) {
        jobStorePort.failJob(jobId, exception.getMessage());
        metrics.incrementFailed(Math.max(1, chunkCount));
        metrics.incrementJobsFailed();
        operationalLogPort.failure(
                new FailureEntry(
                        jobId,
                        documentId,
                        stageOf(exception),
                        exception.getClass().getSimpleName(),
                        exception.getMessage(),
                        false));
        operationalLogPort.audit(
                new AuditEntry(
                        jobId,
                        documentId,
                        AuditAction.JOB_FAILED,
                        EmbeddingStatus.RECEIVED,
                        EmbeddingStatus.FAILED,
                        exception.getMessage(),
                        correlationId));
    }

    static FailureStage stageOf(RuntimeException exception) {
        return exception instanceof ApplicationException applicationException
                        && applicationException.errorCode() instanceof ErrorCode code
                ? code.stage()
                : FailureStage.UNKNOWN;
    }
}
