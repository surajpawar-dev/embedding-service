package com.suraj.groundly.embedding.platform.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class OutboxWriterTest {

    @Test
    void savesAPendingRowWithTheMessage() {
        OutboxEventRepository repository = mock(OutboxEventRepository.class);
        Instant now = Instant.parse("2026-12-31T10:00:00Z");
        UUID aggregate = UUID.randomUUID();

        new OutboxWriter(repository, Clock.fixed(now, ZoneOffset.UTC))
                .enqueue(new OutboxMessage(aggregate, "Created", "q", "g", "d", "{}"));

        ArgumentCaptor<OutboxEventEntity> saved = ArgumentCaptor.forClass(OutboxEventEntity.class);
        verify(repository).save(saved.capture());
        OutboxEventEntity row = saved.getValue();
        assertThat(row.getId()).isNotNull();
        assertThat(row.getAggregateId()).isEqualTo(aggregate);
        assertThat(row.getEventType()).isEqualTo("Created");
        assertThat(row.getDestination()).isEqualTo("q");
        assertThat(row.getMessageGroup()).isEqualTo("g");
        assertThat(row.getDeduplicationId()).isEqualTo("d");
        assertThat(row.getPayload()).isEqualTo("{}");
        assertThat(row.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(row.getCreatedAt()).isEqualTo(now);
        assertThat(row.getNextAttemptAt()).isEqualTo(now);
        assertThat(row.getAttempts()).isZero();
        assertThat(row.getSentAt()).isNull();
    }

    @Test
    void longErrorsAreCut() {
        OutboxEventEntity row =
                OutboxEventEntity.pending(
                        UUID.randomUUID(), "t", "q", null, null, "{}", Instant.EPOCH);

        row.markFailed("x".repeat(5000), Instant.EPOCH, 3);
        assertThat(row.getLastError()).hasSize(2000);

        row.markFailed(null, Instant.EPOCH, 3);
        assertThat(row.getLastError()).isNull();
    }
}
