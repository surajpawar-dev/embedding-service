package com.suraj.rag.embedding.adapter.outbound.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.rag.embedding.adapter.outbound.sqs.EventSerializer;
import com.suraj.rag.embedding.event.EmbeddingCreatedEvent;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class OutboxEventPublisherAdapterTest {

    @Test
    void savesThePendingEventWithItsQueueAndIds() {
        OutboxEventRepository repository = mock(OutboxEventRepository.class);
        EventSerializer serializer = mock(EventSerializer.class);
        Instant now = Instant.parse("2026-12-31T10:00:00Z");
        EmbeddingCreatedEvent event = TestEvents.embeddingCreated();
        when(serializer.embeddingCreatedQueueUrl()).thenReturn("http://sqs/q.fifo");
        when(serializer.toJson(event)).thenReturn("{\"x\":1}");

        new OutboxEventPublisherAdapter(repository, serializer, Clock.fixed(now, ZoneOffset.UTC))
                .publish(event);

        ArgumentCaptor<OutboxEventEntity> saved = ArgumentCaptor.forClass(OutboxEventEntity.class);
        verify(repository).save(saved.capture());
        OutboxEventEntity entity = saved.getValue();
        assertThat(entity.getId()).isNotNull();
        assertThat(entity.getAggregateId()).isEqualTo(event.documentId());
        assertThat(entity.getEventType()).isEqualTo(event.eventType());
        assertThat(entity.getDestination()).isEqualTo("http://sqs/q.fifo");
        assertThat(entity.getMessageGroup()).isEqualTo(event.documentId().toString());
        assertThat(entity.getDeduplicationId()).isEqualTo(event.embeddingJobId().toString());
        assertThat(entity.getPayload()).isEqualTo("{\"x\":1}");
        assertThat(entity.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(entity.getCreatedAt()).isEqualTo(now);
        assertThat(entity.getNextAttemptAt()).isEqualTo(now);
        assertThat(entity.getAttempts()).isZero();
        assertThat(List.of(entity.getLastError() == null)).containsExactly(true);
    }

    @Test
    void longErrorsAreCut() {
        OutboxEventEntity entity =
                OutboxEventEntity.pending(
                        UUID.randomUUID(), "t", "q", null, null, "{}", Instant.EPOCH);

        entity.markFailed("x".repeat(5000), Instant.EPOCH, 3);
        assertThat(entity.getLastError()).hasSize(2000);

        entity.markFailed(null, Instant.EPOCH, 3);
        assertThat(entity.getLastError()).isNull();
    }
}
