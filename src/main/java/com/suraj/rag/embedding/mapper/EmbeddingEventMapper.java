package com.suraj.rag.embedding.mapper;

import com.suraj.rag.embedding.common.EventTypes;
import com.suraj.rag.embedding.domain.EmbeddingStatus;
import com.suraj.rag.embedding.event.EmbeddingCreatedEvent;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class EmbeddingEventMapper {

    public EmbeddingCreatedEvent toCreatedEvent(
            UUID documentId,
            UUID jobId,
            List<UUID> embeddingIds,
            List<UUID> chunkIds,
            String model,
            int dimension,
            EmbeddingStatus status,
            String correlationId) {
        return new EmbeddingCreatedEvent(
                EventTypes.EMBEDDING_CREATED,
                documentId,
                jobId,
                embeddingIds,
                chunkIds,
                model,
                dimension,
                status,
                Instant.now(),
                correlationId,
                null);
    }

    /**
     * Builds the event sent when a document could not be embedded after its last allowed attempt,
     * so the processing service can show the document as failed instead of leaving it READY.
     */
    public EmbeddingCreatedEvent toFailedEvent(
            UUID documentId, String model, int dimension, String errorMessage) {
        return new EmbeddingCreatedEvent(
                EventTypes.EMBEDDING_CREATED,
                documentId,
                UUID.randomUUID(),
                List.of(),
                List.of(),
                model,
                dimension,
                EmbeddingStatus.FAILED,
                Instant.now(),
                null,
                errorMessage);
    }
}
