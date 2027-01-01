package com.suraj.groundly.embedding.domain;

/** Steps of an embedding job that are written to the audit table. */
public enum AuditAction {
    JOB_RECEIVED,
    JOB_READY,
    JOB_FAILED,
    JOB_SKIPPED
}
