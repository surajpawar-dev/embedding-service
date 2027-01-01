package com.suraj.groundly.embedding.adapter.outbound.cache;

import com.suraj.groundly.embedding.config.QueryCacheProperties;
import com.suraj.groundly.embedding.port.outbound.QueryEmbeddingCachePort;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Used while the cache is off: nothing is kept, so every search calls the model. */
@Component
@ConditionalOnProperty(
        prefix = QueryCacheProperties.PREFIX,
        name = QueryCacheProperties.ENABLED_FLAG,
        havingValue = "false",
        matchIfMissing = true)
public class NoQueryEmbeddingCacheAdapter implements QueryEmbeddingCachePort {

    @Override
    public Optional<float[]> find(String model, String query) {
        return Optional.empty();
    }

    @Override
    public void store(String model, String query, float[] embedding) {
        // The cache is off, so there is nothing to keep
    }
}
