package com.suraj.groundly.embedding.mapper;

import com.suraj.groundly.embedding.common.EventTypes;
import com.suraj.groundly.embedding.domain.CompletedJob;
import com.suraj.groundly.embedding.domain.EmbeddingStatus;
import com.suraj.groundly.embedding.event.EmbeddingCreatedEvent;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class EmbeddingEventMapper {

    public EmbeddingCreatedEvent toCreatedEvent(CompletedJob job) {
        return new EmbeddingCreatedEvent(
                EventTypes.EMBEDDING_CREATED,
                job.documentId(),
                job.jobId(),
                job.embeddingIds(),
                job.chunkIds(),
                job.model(),
                job.dimension(),
                EmbeddingStatus.READY,
                Instant.now(),
                job.correlationId(),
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
