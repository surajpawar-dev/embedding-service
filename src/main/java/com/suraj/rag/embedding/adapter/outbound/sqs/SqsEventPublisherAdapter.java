package com.suraj.rag.embedding.adapter.outbound.sqs;

import com.suraj.rag.embedding.config.ResilienceNames;
import com.suraj.rag.embedding.event.EmbeddingCreatedEvent;
import com.suraj.rag.embedding.port.outbound.EventPublisherPort;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

/**
 * Sends events straight to SQS. Used only when the outbox is turned off, for example with the
 * in-memory job store, which has no database to keep an outbox in.
 */
@Component
@ConditionalOnExpression("'${event-publisher.mode:}' == 'sqs' and !${outbox.enabled:true}")
public class SqsEventPublisherAdapter implements EventPublisherPort {

    private final SqsMessageSender sender;
    private final EventSerializer serializer;

    public SqsEventPublisherAdapter(SqsMessageSender sender, EventSerializer serializer) {
        this.sender = sender;
        this.serializer = serializer;
    }

    @Override
    @Retry(name = ResilienceNames.SQS)
    public void publish(EmbeddingCreatedEvent event) {
        sender.send(
                serializer.embeddingCreatedQueueUrl(),
                serializer.toJson(event),
                event.documentId().toString(),
                event.embeddingJobId().toString());
    }
}
