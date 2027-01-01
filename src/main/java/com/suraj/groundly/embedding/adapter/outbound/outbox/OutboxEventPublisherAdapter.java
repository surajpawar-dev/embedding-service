package com.suraj.groundly.embedding.adapter.outbound.outbox;

import com.suraj.groundly.embedding.adapter.outbound.sqs.EventSerializer;
import com.suraj.groundly.embedding.event.EmbeddingCreatedEvent;
import com.suraj.groundly.embedding.platform.outbox.OutboxMessage;
import com.suraj.groundly.embedding.platform.outbox.OutboxWriter;
import com.suraj.groundly.embedding.port.outbound.EventPublisherPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

/**
 * Saves the event in the outbox table. Called inside the transaction that finishes the job, so the
 * event is stored if and only if the job is. The outbox relay sends it afterwards.
 */
@Component
@ConditionalOnExpression("'${event-publisher.mode:}' == 'sqs' and ${outbox.enabled:false}")
public class OutboxEventPublisherAdapter implements EventPublisherPort {

    private final OutboxWriter writer;
    private final EventSerializer serializer;

    public OutboxEventPublisherAdapter(OutboxWriter writer, EventSerializer serializer) {
        this.writer = writer;
        this.serializer = serializer;
    }

    @Override
    public void publish(EmbeddingCreatedEvent event) {
        writer.enqueue(
                new OutboxMessage(
                        event.documentId(),
                        event.eventType(),
                        serializer.embeddingCreatedQueueUrl(),
                        event.documentId().toString(),
                        event.embeddingJobId().toString(),
                        serializer.toJson(event)));
    }
}
