package com.suraj.groundly.embedding.adapter.outbound;

import com.suraj.groundly.embedding.domain.AuditEntry;
import com.suraj.groundly.embedding.domain.FailureEntry;
import com.suraj.groundly.embedding.port.outbound.OperationalLogPort;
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
