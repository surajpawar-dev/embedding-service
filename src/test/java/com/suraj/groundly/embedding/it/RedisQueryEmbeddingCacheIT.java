package com.suraj.groundly.embedding.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.embedding.adapter.outbound.cache.RedisQueryEmbeddingCacheAdapter;
import com.suraj.groundly.embedding.config.QueryCacheProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/** Runs the question cache against a real Redis. */
class RedisQueryEmbeddingCacheIT {

    private static final int REDIS_PORT = 6379;
    private static final Duration TTL = Duration.ofMinutes(5);

    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
                    .withExposedPorts(REDIS_PORT);

    private static LettuceConnectionFactory connections;
    private static StringRedisTemplate redis;

    @BeforeAll
    static void startRedis() {
        REDIS.start();
        connections =
                new LettuceConnectionFactory(
                        new RedisStandaloneConfiguration(
                                REDIS.getHost(), REDIS.getMappedPort(REDIS_PORT)));
        connections.afterPropertiesSet();
        redis = new StringRedisTemplate(connections);
        redis.afterPropertiesSet();
    }

    @AfterAll
    static void stopRedis() {
        connections.destroy();
        REDIS.stop();
    }

    @Test
    void aStoredQuestionIsFoundAgainAndExpires() {
        RedisQueryEmbeddingCacheAdapter cache =
                new RedisQueryEmbeddingCacheAdapter(
                        redis,
                        new QueryCacheProperties(true, TTL, "groundly:test:"),
                        new SimpleMeterRegistry());
        float[] embedding = {0.5f, -0.25f, 1f};

        assertThat(cache.find("nomic", "who approves leave")).isEmpty();
        cache.store("nomic", "who approves leave", embedding);

        assertThat(cache.find("nomic", "who approves leave"))
                .hasValueSatisfying(found -> assertThat(found).containsExactly(embedding));
        assertThat(redis.keys("groundly:test:nomic:*"))
                .singleElement()
                .satisfies(
                        key ->
                                assertThat(redis.getExpire(key))
                                        .isPositive()
                                        .isLessThanOrEqualTo(TTL.toSeconds()));
    }
}
