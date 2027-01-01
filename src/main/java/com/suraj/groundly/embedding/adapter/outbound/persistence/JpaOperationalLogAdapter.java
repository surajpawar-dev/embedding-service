package com.suraj.groundly.embedding.adapter.outbound.persistence;

import com.suraj.groundly.embedding.domain.AuditEntry;
import com.suraj.groundly.embedding.domain.FailureEntry;
import com.suraj.groundly.embedding.entity.EmbeddingAuditEntity;
import com.suraj.groundly.embedding.entity.FailureLogEntity;
import com.suraj.groundly.embedding.platform.aop.Monitored;
import com.suraj.groundly.embedding.port.outbound.OperationalLogPort;
import com.suraj.groundly.embedding.repository.EmbeddingAuditJpaRepository;
import com.suraj.groundly.embedding.repository.FailureLogJpaRepository;
import java.time.Instant;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@Monitored
@ConditionalOnProperty(prefix = "job-store", name = "mode", havingValue = "jpa")
public class JpaOperationalLogAdapter implements OperationalLogPort {

    private final EmbeddingAuditJpaRepository auditRepository;
    private final FailureLogJpaRepository failureRepository;

    public JpaOperationalLogAdapter(
            EmbeddingAuditJpaRepository auditRepository,
            FailureLogJpaRepository failureRepository) {
        this.auditRepository = auditRepository;
        this.failureRepository = failureRepository;
    }

    @Override
    public void audit(AuditEntry entry) {
        EmbeddingAuditEntity entity = new EmbeddingAuditEntity();
        entity.setId(UUID.randomUUID());
        entity.setJobId(entry.jobId());
        entity.setDocumentId(entry.documentId());
        entity.setAction(entry.action().name());
        entity.setStatusBefore(entry.before() == null ? null : entry.before().name());
        entity.setStatusAfter(entry.after() == null ? null : entry.after().name());
        entity.setDetails(entry.details());
        entity.setCorrelationId(entry.correlationId());
        entity.setCreatedAt(Instant.now());
        auditRepository.save(entity);
    }

    @Override
    public void failure(FailureEntry entry) {
        FailureLogEntity entity = new FailureLogEntity();
        entity.setId(UUID.randomUUID());
        entity.setJobId(entry.jobId());
        entity.setDocumentId(entry.documentId());
        entity.setFailureStage(entry.stage());
        entity.setErrorCode(entry.errorCode());
        entity.setErrorMessage(entry.errorMessage());
        entity.setPermanent(entry.permanent());
        entity.setCreatedAt(Instant.now());
        failureRepository.save(entity);
    }
}
