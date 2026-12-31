package com.suraj.rag.embedding.adapter.outbound.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.rag.embedding.adapter.outbound.sqs.SqsMessageSender;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class OutboxRelayTest {

    private static final Instant NOW = Instant.parse("2026-12-31T10:00:00Z");
    private static final String QUEUE = "http://sqs/queue.fifo";

    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);
    private final SqsMessageSender sender = mock(SqsMessageSender.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private OutboxRelay relay;

    @BeforeEach
    void setUp() {
        OutboxProperties properties =
                new OutboxProperties(
                        true,
                        10,
                        2,
                        Duration.ofSeconds(5),
                        Duration.ofMinutes(1),
                        Duration.ofDays(1));
        TransactionTemplate transactions =
                new TransactionTemplate(mock(PlatformTransactionManager.class));
        relay =
                new OutboxRelay(
                        repository,
                        sender,
                        properties,
                        transactions,
                        Clock.fixed(NOW, ZoneOffset.UTC),
                        meters);
    }

    private static OutboxEventEntity event() {
        UUID documentId = UUID.randomUUID();
        return OutboxEventEntity.pending(
                documentId, "EmbeddingCreated", QUEUE, documentId.toString(), "job-1", "{}", NOW);
    }

    @Test
    void sendsDueEventsAndMarksThemSent() {
        OutboxEventEntity event = event();
        when(repository.lockDue(NOW, 10)).thenReturn(List.of(event));

        assertThat(relay.relay()).isEqualTo(1);

        verify(sender).send(QUEUE, "{}", event.getMessageGroup(), "job-1");
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.SENT);
        assertThat(event.getSentAt()).isEqualTo(NOW);
        assertThat(meters.counter("rag.outbox.sent").count()).isEqualTo(1);
    }

    @Test
    void failedSendIsRetriedLaterThenGivenUp() {
        OutboxEventEntity event = event();
        when(repository.lockDue(any(), anyInt())).thenReturn(List.of(event));
        doThrow(new IllegalStateException("queue down"))
                .when(sender)
                .send(anyString(), anyString(), anyString(), anyString());

        assertThat(relay.relay()).isZero();
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(event.getAttempts()).isEqualTo(1);
        assertThat(event.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(5));
        assertThat(event.getLastError()).isEqualTo("queue down");

        relay.relay();
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(meters.counter("rag.outbox.failed").count()).isEqualTo(2);
    }

    @Test
    void cleanUpRemovesSentEventsPastRetention() {
        when(repository.deleteSentBefore(eq(OutboxStatus.SENT), eq(NOW.minus(Duration.ofDays(1)))))
                .thenReturn(3);

        assertThat(relay.cleanUp()).isEqualTo(3);
    }

    @Test
    void pendingGaugeReadsTheRepository() {
        when(repository.countByStatus(OutboxStatus.PENDING)).thenReturn(4L);

        assertThat(meters.get("rag.outbox.pending").gauge().value()).isEqualTo(4.0);
    }
}
