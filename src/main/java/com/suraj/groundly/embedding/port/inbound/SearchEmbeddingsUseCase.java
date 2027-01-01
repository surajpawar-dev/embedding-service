package com.suraj.groundly.embedding.port.inbound;

import com.suraj.groundly.embedding.dto.EmbeddingSearchRequest;
import com.suraj.groundly.embedding.dto.EmbeddingSearchResponse;

public interface SearchEmbeddingsUseCase {
    EmbeddingSearchResponse search(EmbeddingSearchRequest request);
}
