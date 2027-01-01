package com.suraj.groundly.embedding.config;

import com.suraj.groundly.embedding.platform.concurrency.BoundedExecutors;
import com.suraj.groundly.embedding.platform.concurrency.PoolSettings;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * The pool that embeds SQS messages. Its size comes from {@code embedding.workers} and its queue
 * from {@code embedding.queue-capacity}; on shutdown it finishes the messages it already took.
 */
@Configuration
@ConditionalOnProperty(prefix = "aws.sqs", name = "listener-enabled", havingValue = "true")
public class SqsConsumerConfig {

    public static final String CONSUMER_EXECUTOR = "sqsConsumerExecutor";
    private static final String THREAD_PREFIX = "sqs-embed-";

    @Bean(name = CONSUMER_EXECUTOR)
    ThreadPoolTaskExecutor sqsConsumerExecutor(
            EmbeddingProperties embedding, AwsSqsProperties sqs) {
        Duration awaitTermination = Duration.ofSeconds(sqs.sqs().visibilityTimeoutSeconds());
        return BoundedExecutors.create(
                THREAD_PREFIX,
                new PoolSettings(
                        embedding.workers(),
                        embedding.workers(),
                        embedding.queueCapacity(),
                        Duration.ofSeconds(60),
                        awaitTermination));
    }
}
