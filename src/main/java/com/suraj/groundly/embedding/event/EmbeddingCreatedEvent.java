package com.suraj.groundly.embedding.event;

import com.suraj.groundly.embedding.domain.EmbeddingStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record EmbeddingCreatedEvent(
        String eventType,
        UUID documentId,
        UUID embeddingJobId,
        List<UUID> embeddingIds,
        List<UUID> chunkIds,
        String embeddingModel,
        int embeddingDimension,
        EmbeddingStatus status,
        Instant createdAt,
        String correlationId,
        String errorMessage) {}
