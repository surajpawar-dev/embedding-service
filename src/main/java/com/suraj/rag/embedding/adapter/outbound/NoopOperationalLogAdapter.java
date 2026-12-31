package com.suraj.rag.embedding.adapter.outbound;

import com.suraj.rag.embedding.domain.AuditEntry;
import com.suraj.rag.embedding.domain.FailureEntry;
import com.suraj.rag.embedding.port.outbound.OperationalLogPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Used with the in-memory job store, where there is no database to keep the logs in. */
@Component
@ConditionalOnProperty(prefix = "job-store", name = "mode", havingValue = "in-memory")
public class NoopOperationalLogAdapter implements OperationalLogPort {

    @Override
    public void audit(AuditEntry entry) {
        // nothing to keep without a database; the application log already has the step
    }

    @Override
    public void failure(FailureEntry entry) {
        // nothing to keep without a database; the application log already has the error
    }
}
