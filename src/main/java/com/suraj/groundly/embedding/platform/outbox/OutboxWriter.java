package com.suraj.groundly.embedding.platform.outbox;

import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saves a message in the outbox table. It must run inside the transaction that saves the change the
 * message describes, so both are stored or neither is.
 */
@Component
@ConditionalOnProperty(prefix = "outbox", name = "enabled", havingValue = "true")
public class OutboxWriter {

    private final OutboxEventRepository repository;
    private final Clock clock;

    public OutboxWriter(OutboxEventRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(OutboxMessage message) {
        repository.save(
                OutboxEventEntity.pending(
                        message.aggregateId(),
                        message.eventType(),
                        message.destination(),
                        message.messageGroup(),
                        message.deduplicationId(),
                        message.payload(),
                        clock.instant()));
    }
}
