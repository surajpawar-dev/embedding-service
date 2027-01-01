package com.suraj.groundly.embedding.adapter.outbound.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.groundly.embedding.config.QueryCacheProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class RedisQueryEmbeddingCacheAdapterTest {

    private static final String MODEL = "nomic";
    private static final String QUERY = "leave policy";
    private static final Duration TTL = Duration.ofMinutes(10);

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);

    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private RedisQueryEmbeddingCacheAdapter cache;

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(values);
        cache =
                new RedisQueryEmbeddingCacheAdapter(
                        redis, new QueryCacheProperties(true, TTL, "groundly:q:"), meters);
    }

    @Test
    void aCachedQuestionIsAHit() {
        float[] embedding = {1f, 2f};
        when(values.get(anyString())).thenReturn(EmbeddingCodec.encode(embedding));

        assertThat(cache.find(MODEL, QUERY))
                .hasValueSatisfying(found -> assertThat(found).containsExactly(embedding));
        assertThat(count("hit")).isEqualTo(1.0);
    }

    @Test
    void aNewQuestionIsAMiss() {
        assertThat(cache.find(MODEL, QUERY)).isEmpty();
        assertThat(count("miss")).isEqualTo(1.0);
    }

    @Test
    void anUnreachableRedisIsSkipped() {
        when(values.get(anyString())).thenThrow(new RedisConnectionFailureException("down"));

        assertThat(cache.find(MODEL, QUERY)).isEmpty();
        assertThat(count("error")).isEqualTo(1.0);
    }

    @Test
    void storingKeepsTheEmbeddingForTheTtl() {
        cache.store(MODEL, QUERY, new float[] {1f});

        verify(values)
                .set(
                        EmbeddingCodec.key("groundly:q:", MODEL, QUERY),
                        EmbeddingCodec.encode(new float[] {1f}),
                        TTL);
    }

    @Test
    void aFailedStoreDoesNotFailTheSearch() {
        doThrow(new RedisConnectionFailureException("down"))
                .when(values)
                .set(anyString(), anyString(), any(Duration.class));

        cache.store(MODEL, QUERY, new float[] {1f});

        assertThat(count("error")).isEqualTo(1.0);
    }

    @Test
    void aMissingTtlFallsBackToOneHour() {
        assertThat(new QueryCacheProperties(true, null, "p").ttl()).isEqualTo(Duration.ofHours(1));
    }

    private double count(String result) {
        return meters.counter(
                        RedisQueryEmbeddingCacheAdapter.METRIC,
                        RedisQueryEmbeddingCacheAdapter.RESULT_TAG,
                        result)
                .count();
    }
}
