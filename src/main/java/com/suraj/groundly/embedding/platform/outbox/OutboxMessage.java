package com.suraj.groundly.embedding.platform.outbox;

import java.util.UUID;

/**
 * A message to save in the outbox.
 *
 * @param aggregateId the record the event is about, for example a document id
 * @param eventType the event's name
 * @param destination where the relay sends it, for example a queue URL
 * @param messageGroup FIFO message group, or null
 * @param deduplicationId FIFO deduplication id, or null
 * @param payload the message body
 */
public record OutboxMessage(
        UUID aggregateId,
        String eventType,
        String destination,
        String messageGroup,
        String deduplicationId,
        String payload) {}
