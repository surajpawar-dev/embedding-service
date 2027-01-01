package com.suraj.groundly.embedding.adapter.outbound.cache;

import com.suraj.groundly.embedding.config.QueryCacheProperties;
import com.suraj.groundly.embedding.port.outbound.QueryEmbeddingCachePort;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Keeps question embeddings in Redis. Redis is a shortcut, not a dependency: when it cannot be
 * reached the search goes on and calls the model as if the question were new.
 */
@Component
@ConditionalOnProperty(
        prefix = QueryCacheProperties.PREFIX,
        name = QueryCacheProperties.ENABLED_FLAG,
        havingValue = "true")
public class RedisQueryEmbeddingCacheAdapter implements QueryEmbeddingCachePort {

    static final String METRIC = "groundly.query.embedding.cache";
    static final String RESULT_TAG = "result";

    private static final Logger log =
            LoggerFactory.getLogger(RedisQueryEmbeddingCacheAdapter.class);

    private final StringRedisTemplate redis;
    private final QueryCacheProperties properties;
    private final Counter hits;
    private final Counter misses;
    private final Counter errors;

    public RedisQueryEmbeddingCacheAdapter(
            StringRedisTemplate redis, QueryCacheProperties properties, MeterRegistry meters) {
        this.redis = redis;
        this.properties = properties;
        this.hits = meters.counter(METRIC, RESULT_TAG, "hit");
        this.misses = meters.counter(METRIC, RESULT_TAG, "miss");
        this.errors = meters.counter(METRIC, RESULT_TAG, "error");
    }

    @Override
    public Optional<float[]> find(String model, String query) {
        try {
            String value = redis.opsForValue().get(key(model, query));
            if (value == null) {
                misses.increment();
                return Optional.empty();
            }
            hits.increment();
            return Optional.of(EmbeddingCodec.decode(value));
        } catch (DataAccessException | IllegalArgumentException exception) {
            unavailable(exception);
            return Optional.empty();
        }
    }

    @Override
    public void store(String model, String query, float[] embedding) {
        try {
            redis.opsForValue()
                    .set(key(model, query), EmbeddingCodec.encode(embedding), properties.ttl());
        } catch (DataAccessException exception) {
            unavailable(exception);
        }
    }

    private String key(String model, String query) {
        return EmbeddingCodec.key(properties.keyPrefix(), model, query);
    }

    private void unavailable(RuntimeException exception) {
        errors.increment();
        String reason = exception.getMessage();
        log.warn("Query embedding cache skipped: {}", reason);
    }
}
