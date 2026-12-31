package com.suraj.rag.embedding.adapter.outbound.outbox;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Outbox relay settings, under {@code outbox.*}.
 *
 * @param enabled write events to the outbox table and send them from there
 * @param batchSize events sent per relay run
 * @param maxAttempts tries before an event is marked FAILED
 * @param retryDelay wait before the first retry; it doubles each time, up to {@code maxRetryDelay}
 * @param retention how long sent events are kept
 */
@ConfigurationProperties(prefix = "outbox")
public record OutboxProperties(
        boolean enabled,
        int batchSize,
        int maxAttempts,
        Duration retryDelay,
        Duration maxRetryDelay,
        Duration retention) {

    private static final int DEFAULT_BATCH = 50;
    private static final int DEFAULT_ATTEMPTS = 10;

    public OutboxProperties {
        batchSize = batchSize <= 0 ? DEFAULT_BATCH : batchSize;
        maxAttempts = maxAttempts <= 0 ? DEFAULT_ATTEMPTS : maxAttempts;
        retryDelay = retryDelay == null ? Duration.ofSeconds(5) : retryDelay;
        maxRetryDelay = maxRetryDelay == null ? Duration.ofMinutes(10) : maxRetryDelay;
        retention = retention == null ? Duration.ofDays(7) : retention;
    }

    /** Delay before the given retry, doubling each time and capped. */
    public Duration delayFor(int attempt) {
        long factor = 1L << Math.min(Math.max(attempt - 1, 0), 20);
        Duration delay = retryDelay.multipliedBy(factor);
        return delay.compareTo(maxRetryDelay) > 0 ? maxRetryDelay : delay;
    }
}
