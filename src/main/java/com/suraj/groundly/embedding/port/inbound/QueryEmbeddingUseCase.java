package com.suraj.groundly.embedding.port.inbound;

import com.suraj.groundly.embedding.dto.EmbeddingResponse;
import com.suraj.groundly.embedding.dto.StatusResponse;
import java.util.Optional;
import java.util.UUID;

public interface QueryEmbeddingUseCase {
    Optional<EmbeddingResponse> findByChunkId(UUID chunkId);

    StatusResponse getDocumentStatus(UUID documentId);
}
