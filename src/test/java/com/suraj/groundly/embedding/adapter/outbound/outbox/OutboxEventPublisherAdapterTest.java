package com.suraj.groundly.embedding.adapter.outbound.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.groundly.embedding.adapter.outbound.sqs.EventSerializer;
import com.suraj.groundly.embedding.event.EmbeddingCreatedEvent;
import com.suraj.groundly.embedding.platform.outbox.OutboxMessage;
import com.suraj.groundly.embedding.platform.outbox.OutboxWriter;
import org.junit.jupiter.api.Test;

class OutboxEventPublisherAdapterTest {

    @Test
    void queuesTheEventForTheEmbeddingCreatedQueue() {
        OutboxWriter writer = mock(OutboxWriter.class);
        EventSerializer serializer = mock(EventSerializer.class);
        EmbeddingCreatedEvent event = TestEvents.embeddingCreated();
        when(serializer.embeddingCreatedQueueUrl()).thenReturn("http://sqs/q.fifo");
        when(serializer.toJson(event)).thenReturn("{}");

        new OutboxEventPublisherAdapter(writer, serializer).publish(event);

        verify(writer)
                .enqueue(
                        new OutboxMessage(
                                event.documentId(),
                                event.eventType(),
                                "http://sqs/q.fifo",
                                event.documentId().toString(),
                                event.embeddingJobId().toString(),
                                "{}"));
        assertThat(event.eventType()).isNotBlank();
    }
}
