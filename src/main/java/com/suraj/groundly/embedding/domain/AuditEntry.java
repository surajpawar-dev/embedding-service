package com.suraj.groundly.embedding.domain;

import java.util.UUID;

/** One step of an embedding job, written to the audit table. */
public record AuditEntry(
        UUID jobId,
        UUID documentId,
        AuditAction action,
        EmbeddingStatus before,
        EmbeddingStatus after,
        String details,
        String correlationId) {}
