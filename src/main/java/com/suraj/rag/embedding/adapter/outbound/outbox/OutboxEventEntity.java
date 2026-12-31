package com.suraj.rag.embedding.adapter.outbound.outbox;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** An event waiting to be sent to SQS, saved with the change that produced it. */
@Entity
@Table(name = "outbox_events")
public class OutboxEventEntity {

    private static final int MAX_ERROR_LENGTH = 2000;

    @Id private UUID id;

    @Column(nullable = false)
    private UUID aggregateId;

    @Column(nullable = false)
    private String eventType;

    @Column(nullable = false)
    private String destination;

    private String messageGroup;
    private String deduplicationId;

    @Column(nullable = false)
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OutboxStatus status;

    private int attempts;

    @Column(nullable = false)
    private Instant nextAttemptAt;

    private String lastError;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant sentAt;

    protected OutboxEventEntity() {}

    public static OutboxEventEntity pending(
            UUID aggregateId,
            String eventType,
            String destination,
            String messageGroup,
            String deduplicationId,
            String payload,
            Instant now) {
        OutboxEventEntity entity = new OutboxEventEntity();
        entity.id = UUID.randomUUID();
        entity.aggregateId = aggregateId;
        entity.eventType = eventType;
        entity.destination = destination;
        entity.messageGroup = messageGroup;
        entity.deduplicationId = deduplicationId;
        entity.payload = payload;
        entity.status = OutboxStatus.PENDING;
        entity.nextAttemptAt = now;
        entity.createdAt = now;
        return entity;
    }

    public void markSent(Instant now) {
        status = OutboxStatus.SENT;
        sentAt = now;
        lastError = null;
    }

    /** Schedules another try, or gives up once the attempts are used up. */
    public void markFailed(String error, Instant nextAttempt, int maxAttempts) {
        attempts++;
        lastError =
                error == null
                        ? null
                        : error.substring(0, Math.min(error.length(), MAX_ERROR_LENGTH));
        if (attempts >= maxAttempts) {
            status = OutboxStatus.FAILED;
        } else {
            nextAttemptAt = nextAttempt;
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getAggregateId() {
        return aggregateId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getDestination() {
        return destination;
    }

    public String getMessageGroup() {
        return messageGroup;
    }

    public String getDeduplicationId() {
        return deduplicationId;
    }

    public String getPayload() {
        return payload;
    }

    public OutboxStatus getStatus() {
        return status;
    }

    public int getAttempts() {
        return attempts;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public String getLastError() {
        return lastError;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getSentAt() {
        return sentAt;
    }
}
