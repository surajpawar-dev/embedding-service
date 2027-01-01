package com.suraj.groundly.embedding.domain;

import java.util.UUID;

/** The stored result of embedding one chunk. */
public record ChunkEmbedding(
        UUID jobId,
        UUID documentId,
        UUID chunkId,
        UUID embeddingId,
        String model,
        int dimension,
        String checksum,
        EmbeddingStatus status) {}
