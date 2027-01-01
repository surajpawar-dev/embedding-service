package com.suraj.groundly.embedding.domain;

import java.util.List;
import java.util.UUID;

/** A finished embedding job, used to build the embedding-created event. */
public record CompletedJob(
        UUID jobId,
        UUID documentId,
        List<UUID> embeddingIds,
        List<UUID> chunkIds,
        String model,
        int dimension,
        String correlationId) {

    public CompletedJob {
        embeddingIds = List.copyOf(embeddingIds);
        chunkIds = List.copyOf(chunkIds);
    }
}
