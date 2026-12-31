package com.suraj.rag.embedding.adapter.outbound.outbox;

/** Where an outbox event stands. */
public enum OutboxStatus {
    PENDING,
    SENT,
    FAILED
}
