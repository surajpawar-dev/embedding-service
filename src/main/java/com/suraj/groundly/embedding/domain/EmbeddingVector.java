package com.suraj.groundly.embedding.domain;

import java.time.Instant;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record EmbeddingVector(
        UUID embeddingId,
        UUID chunkId,
        UUID documentId,
        Integer chunkOrder,
        String content,
        float[] embedding,
        String embeddingModel,
        int embeddingDimension,
        Integer pageNumber,
        String section,
        String title,
        String language,
        String source,
        UUID parentChunkId,
        Map<String, Object> metadata,
        String documentChecksum,
        String checksum,
        String ownerId,
        Instant createdAt) {

    @Override
    public boolean equals(Object other) {
        return other instanceof EmbeddingVector that
                && Objects.equals(embeddingId, that.embeddingId)
                && Objects.equals(chunkId, that.chunkId)
                && Arrays.equals(embedding, that.embedding)
                && Objects.equals(embeddingModel, that.embeddingModel)
                && Objects.equals(checksum, that.checksum);
    }

    @Override
    public int hashCode() {
        return Objects.hash(embeddingId, chunkId, embeddingModel, checksum)
                + 31 * Arrays.hashCode(embedding);
    }

    /** Leaves out the chunk text and the vector, which are large and not useful in logs. */
    @Override
    public String toString() {
        return "EmbeddingVector[embeddingId=%s, chunkId=%s, documentId=%s, model=%s, dimension=%d]"
                .formatted(embeddingId, chunkId, documentId, embeddingModel, embeddingDimension);
    }
}
