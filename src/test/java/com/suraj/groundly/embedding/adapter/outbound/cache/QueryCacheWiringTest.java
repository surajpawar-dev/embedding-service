package com.suraj.groundly.embedding.adapter.outbound.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.suraj.groundly.embedding.config.QueryCacheProperties;
import com.suraj.groundly.embedding.port.outbound.QueryEmbeddingCachePort;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

class QueryCacheWiringTest {

    private final ApplicationContextRunner context =
            new ApplicationContextRunner()
                    .withUserConfiguration(
                            Collaborators.class,
                            NoQueryEmbeddingCacheAdapter.class,
                            RedisQueryEmbeddingCacheAdapter.class)
                    .withPropertyValues("query-cache.key-prefix=groundly:q:");

    @Test
    void theCacheIsOffByDefault() {
        context.run(
                started ->
                        assertThat(started.getBean(QueryEmbeddingCachePort.class))
                                .isInstanceOf(NoQueryEmbeddingCacheAdapter.class));
    }

    @Test
    void turningTheCacheOnUsesRedis() {
        context.withPropertyValues("query-cache.enabled=true")
                .run(
                        started ->
                                assertThat(started.getBean(QueryEmbeddingCachePort.class))
                                        .isInstanceOf(RedisQueryEmbeddingCacheAdapter.class));
    }

    @Configuration
    @EnableConfigurationProperties(QueryCacheProperties.class)
    static class Collaborators {

        @Bean
        StringRedisTemplate redis() {
            return mock(StringRedisTemplate.class);
        }

        @Bean
        MeterRegistry meters() {
            return new SimpleMeterRegistry();
        }
    }
}
