package com.suraj.groundly.embedding.adapter.outbound.opensearch;

import com.suraj.groundly.embedding.domain.EmbeddingVector;
import com.suraj.groundly.embedding.port.outbound.VectorStorePort.ScoredEmbeddingVector;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

final class TestVectors {

    static final String MODEL = "test-model";

    private TestVectors() {}

    static EmbeddingVector vector(UUID documentId, String content, float... embedding) {
        return ownedVector(documentId, null, content, embedding);
    }

    static EmbeddingVector ownedVector(
            UUID documentId, String ownerId, String content, float... embedding) {
        return new EmbeddingVector(
                UUID.randomUUID(),
                UUID.randomUUID(),
                documentId,
                0,
                content,
                embedding,
                MODEL,
                embedding.length,
                1,
                null,
                null,
                "en",
                "test.pdf",
                null,
                Map.of(),
                "doc-checksum",
                "chunk-checksum",
                ownerId,
                Instant.now());
    }

    static ScoredEmbeddingVector scored(EmbeddingVector vector, double score) {
        return new ScoredEmbeddingVector(vector, score);
    }
}
