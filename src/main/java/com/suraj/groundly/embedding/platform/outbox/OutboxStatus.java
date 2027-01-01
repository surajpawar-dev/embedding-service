package com.suraj.groundly.embedding.platform.outbox;

/** Where an outbox event stands. */
public enum OutboxStatus {
    PENDING,
    SENT,
    FAILED
}
