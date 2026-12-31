package com.suraj.rag.embedding.adapter.outbound.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class OutboxPropertiesTest {

    @Test
    void fillsDefaults() {
        OutboxProperties properties = new OutboxProperties(true, 0, 0, null, null, null);

        assertThat(properties.batchSize()).isEqualTo(50);
        assertThat(properties.maxAttempts()).isEqualTo(10);
        assertThat(properties.retryDelay()).isEqualTo(Duration.ofSeconds(5));
        assertThat(properties.maxRetryDelay()).isEqualTo(Duration.ofMinutes(10));
        assertThat(properties.retention()).isEqualTo(Duration.ofDays(7));
    }

    @Test
    void delayDoublesUpToTheCap() {
        OutboxProperties properties =
                new OutboxProperties(
                        true, 1, 5, Duration.ofSeconds(1), Duration.ofSeconds(5), Duration.ZERO);

        assertThat(properties.delayFor(0)).isEqualTo(Duration.ofSeconds(1));
        assertThat(properties.delayFor(1)).isEqualTo(Duration.ofSeconds(1));
        assertThat(properties.delayFor(2)).isEqualTo(Duration.ofSeconds(2));
        assertThat(properties.delayFor(3)).isEqualTo(Duration.ofSeconds(4));
        assertThat(properties.delayFor(4)).isEqualTo(Duration.ofSeconds(5));
        assertThat(properties.delayFor(60)).isEqualTo(Duration.ofSeconds(5));
    }
}
