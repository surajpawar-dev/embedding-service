package com.suraj.groundly.embedding.adapter.outbound.sqs;

import com.suraj.groundly.embedding.config.ResilienceNames;
import com.suraj.groundly.embedding.event.EmbeddingCreatedEvent;
import com.suraj.groundly.embedding.platform.outbox.MessageSender;
import com.suraj.groundly.embedding.port.outbound.EventPublisherPort;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

/**
 * Sends events straight to SQS. Used only when the outbox is turned off, for example with the
 * in-memory job store, which has no database to keep an outbox in.
 */
@Component
@ConditionalOnExpression("'${event-publisher.mode:}' == 'sqs' and !${outbox.enabled:false}")
public class SqsEventPublisherAdapter implements EventPublisherPort {

    private final MessageSender sender;
    private final EventSerializer serializer;

    public SqsEventPublisherAdapter(MessageSender sender, EventSerializer serializer) {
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
