package com.suraj.groundly.embedding.adapter.outbound.outbox;

import com.suraj.groundly.embedding.domain.EmbeddingStatus;
import com.suraj.groundly.embedding.event.EmbeddingCreatedEvent;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class TestEvents {

    private TestEvents() {}

    public static EmbeddingCreatedEvent embeddingCreated() {
        return new EmbeddingCreatedEvent(
                "EmbeddingCreated",
                UUID.randomUUID(),
                UUID.randomUUID(),
                List.of(UUID.randomUUID()),
                List.of(UUID.randomUUID()),
                "nomic-embed-text",
                768,
                EmbeddingStatus.READY,
                Instant.now(),
                "corr-1",
                null);
    }
}
