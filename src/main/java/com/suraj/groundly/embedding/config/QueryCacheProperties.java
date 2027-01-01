package com.suraj.groundly.embedding.config;

import jakarta.validation.constraints.NotBlank;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Cache of search question embeddings in Redis.
 *
 * @param enabled off by default; the service then calls the model for every search
 * @param ttl how long a cached embedding is kept
 * @param keyPrefix prefix of every Redis key this service writes
 */
@Validated
@ConfigurationProperties(prefix = "query-cache")
public record QueryCacheProperties(boolean enabled, Duration ttl, @NotBlank String keyPrefix) {

    public static final String PREFIX = "query-cache";
    public static final String ENABLED_FLAG = "enabled";
    private static final Duration DEFAULT_TTL = Duration.ofHours(1);

    public QueryCacheProperties {
        ttl = ttl == null || ttl.isZero() || ttl.isNegative() ? DEFAULT_TTL : ttl;
    }
}
