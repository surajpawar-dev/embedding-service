package com.suraj.groundly.embedding.port.inbound;

import java.util.UUID;

public interface DeleteEmbeddingUseCase {
    void deleteByChunkId(UUID chunkId);
}
