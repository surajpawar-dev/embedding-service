package com.suraj.groundly.embedding.port.outbound;

import java.util.Optional;

/** Keeps embeddings of search questions so a repeated question skips the model call. */
public interface QueryEmbeddingCachePort {

    Optional<float[]> find(String model, String query);

    void store(String model, String query, float[] embedding);
}
