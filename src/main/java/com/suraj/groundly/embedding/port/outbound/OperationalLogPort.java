package com.suraj.groundly.embedding.port.outbound;

import com.suraj.groundly.embedding.domain.AuditEntry;
import com.suraj.groundly.embedding.domain.FailureEntry;

/** Keeps the audit trail and the failure log of embedding jobs. */
public interface OperationalLogPort {

    void audit(AuditEntry entry);

    void failure(FailureEntry entry);
}
