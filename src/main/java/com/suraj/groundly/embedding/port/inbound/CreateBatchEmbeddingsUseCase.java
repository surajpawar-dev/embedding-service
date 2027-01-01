package com.suraj.groundly.embedding.port.inbound;

import com.suraj.groundly.embedding.dto.BatchEmbeddingRequest;
import com.suraj.groundly.embedding.dto.EmbeddingResponse;
import java.util.List;

public interface CreateBatchEmbeddingsUseCase {
    List<EmbeddingResponse> createBatch(BatchEmbeddingRequest request);
}
