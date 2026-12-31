package com.suraj.rag.embedding.adapter.outbound.outbox;

import com.suraj.rag.embedding.adapter.outbound.sqs.EventSerializer;
import com.suraj.rag.embedding.event.EmbeddingCreatedEvent;
import com.suraj.rag.embedding.port.outbound.EventPublisherPort;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

/**
 * Saves the event in the outbox table. Called inside the transaction that finishes the job, so the
 * event is stored if and only if the job is. The relay sends it afterwards.
 */
@Component
@ConditionalOnExpression("'${event-publisher.mode:}' == 'sqs' and ${outbox.enabled:true}")
public class OutboxEventPublisherAdapter implements EventPublisherPort {

    private final OutboxEventRepository repository;
    private final EventSerializer serializer;
    private final Clock clock;

    public OutboxEventPublisherAdapter(
            OutboxEventRepository repository, EventSerializer serializer, Clock clock) {
        this.repository = repository;
        this.serializer = serializer;
        this.clock = clock;
    }

    @Override
    public void publish(EmbeddingCreatedEvent event) {
        repository.save(
                OutboxEventEntity.pending(
                        event.documentId(),
                        event.eventType(),
                        serializer.embeddingCreatedQueueUrl(),
                        event.documentId().toString(),
                        event.embeddingJobId().toString(),
                        serializer.toJson(event),
                        clock.instant()));
    }
}
