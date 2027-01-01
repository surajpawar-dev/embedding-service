package com.suraj.groundly.embedding.platform.concurrency;

import java.time.Duration;

/**
 * Size and shutdown limits of a thread pool. Every pool is bounded: once the queue is full the
 * submitting thread runs the task itself, which slows producers down instead of dropping work.
 */
public record PoolSettings(
        int coreSize,
        int maxSize,
        int queueCapacity,
        Duration keepAlive,
        Duration awaitTermination) {

    private static final int DEFAULT_CORE = 4;
    private static final int DEFAULT_QUEUE = 100;
    private static final Duration DEFAULT_KEEP_ALIVE = Duration.ofSeconds(60);
    private static final Duration DEFAULT_AWAIT = Duration.ofSeconds(30);

    public PoolSettings {
        coreSize = coreSize <= 0 ? DEFAULT_CORE : coreSize;
        maxSize = Math.max(maxSize, coreSize);
        queueCapacity = queueCapacity <= 0 ? DEFAULT_QUEUE : queueCapacity;
        keepAlive = keepAlive == null ? DEFAULT_KEEP_ALIVE : keepAlive;
        awaitTermination = awaitTermination == null ? DEFAULT_AWAIT : awaitTermination;
    }
}
