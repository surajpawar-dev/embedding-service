package com.suraj.groundly.embedding.port.inbound;

import com.suraj.groundly.embedding.dto.CreateEmbeddingRequest;
import com.suraj.groundly.embedding.dto.EmbeddingResponse;

public interface CreateEmbeddingUseCase {
    EmbeddingResponse create(CreateEmbeddingRequest request);
}
