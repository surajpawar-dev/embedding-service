package com.suraj.rag.embedding.adapter.outbound.outbox;

import com.suraj.rag.embedding.adapter.outbound.sqs.SqsMessageSender;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends pending outbox events to SQS. Each run locks a batch, sends it and records the result in
 * the same transaction. A failed send is retried with a growing delay and marked FAILED after the
 * last attempt. Delivery is at least once, so consumers must tolerate a repeated event.
 */
@Component
@ConditionalOnExpression("'${event-publisher.mode:}' == 'sqs' and ${outbox.enabled:true}")
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final String METRIC_SENT = "rag.outbox.sent";
    private static final String METRIC_FAILED = "rag.outbox.failed";
    private static final String METRIC_PENDING = "rag.outbox.pending";

    private final OutboxEventRepository repository;
    private final SqsMessageSender sender;
    private final OutboxProperties properties;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final Counter sent;
    private final Counter failed;

    public OutboxRelay(
            OutboxEventRepository repository,
            SqsMessageSender sender,
            OutboxProperties properties,
            TransactionTemplate transactions,
            Clock clock,
            MeterRegistry meterRegistry) {
        this.repository = repository;
        this.sender = sender;
        this.properties = properties;
        this.transactions = transactions;
        this.clock = clock;
        this.sent = meterRegistry.counter(METRIC_SENT);
        this.failed = meterRegistry.counter(METRIC_FAILED);
        Gauge.builder(METRIC_PENDING, repository, repo -> repo.countByStatus(OutboxStatus.PENDING))
                .register(meterRegistry);
    }

    /** Sends one batch and returns how many events were sent. */
    @Scheduled(fixedDelayString = "${outbox.poll-interval-ms:1000}")
    public int relay() {
        Integer count = transactions.execute(status -> sendBatch());
        return count == null ? 0 : count;
    }

    private int sendBatch() {
        Instant now = clock.instant();
        List<OutboxEventEntity> due = repository.lockDue(now, properties.batchSize());
        int delivered = 0;
        for (OutboxEventEntity event : due) {
            try {
                sender.send(
                        event.getDestination(),
                        event.getPayload(),
                        event.getMessageGroup(),
                        event.getDeduplicationId());
                event.markSent(now);
                sent.increment();
                delivered++;
            } catch (RuntimeException exception) {
                event.markFailed(
                        exception.getMessage(),
                        now.plus(properties.delayFor(event.getAttempts() + 1)),
                        properties.maxAttempts());
                failed.increment();
                logFailure(event, exception);
            }
        }
        return delivered;
    }

    /** Removes sent events older than the retention period. */
    @Scheduled(cron = "${outbox.cleanup-cron:0 30 3 * * *}")
    public int cleanUp() {
        Instant before = clock.instant().minus(properties.retention());
        Integer removed =
                transactions.execute(
                        status -> repository.deleteSentBefore(OutboxStatus.SENT, before));
        return removed == null ? 0 : removed;
    }

    private static void logFailure(OutboxEventEntity event, RuntimeException exception) {
        String id = event.getId().toString();
        int attempts = event.getAttempts();
        if (event.getStatus() == OutboxStatus.FAILED) {
            log.error("Outbox event gave up after {} attempts: id={}", attempts, id, exception);
        } else {
            log.warn(
                    "Outbox event send failed, will retry: id={} attempt={} error={}",
                    id,
                    attempts,
                    exception.getMessage());
        }
    }
}
