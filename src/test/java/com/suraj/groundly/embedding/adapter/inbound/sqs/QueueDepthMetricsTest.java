package com.suraj.groundly.embedding.adapter.inbound.sqs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.groundly.embedding.config.AwsSqsProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesResponse;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;
import software.amazon.awssdk.services.sqs.model.QueueDoesNotExistException;

class QueueDepthMetricsTest {

    private static final String BASE = "http://localhost:4566/000000000000/";

    private final SqsClient sqsClient = mock(SqsClient.class);
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    @BeforeEach
    void answerWithSizes() {
        when(sqsClient.getQueueAttributes(any(GetQueueAttributesRequest.class)))
                .thenAnswer(
                        invocation -> {
                            GetQueueAttributesRequest request = invocation.getArgument(0);
                            boolean deadLetter = request.queueUrl().endsWith("-dlq");
                            return GetQueueAttributesResponse.builder()
                                    .attributes(
                                            Map.of(
                                                    QueueAttributeName
                                                            .APPROXIMATE_NUMBER_OF_MESSAGES,
                                                    deadLetter ? "2" : "40",
                                                    QueueAttributeName
                                                            .APPROXIMATE_NUMBER_OF_MESSAGES_NOT_VISIBLE,
                                                    deadLetter ? "0" : "3"))
                                    .build();
                        });
    }

    @Test
    void watchesEachQueueAndItsDeadLetterQueue() {
        QueueDepthMetrics metrics =
                new QueueDepthMetrics(sqsClient, properties(), registry, "-dlq");

        assertThat(metrics.watchedQueues())
                .containsExactlyInAnyOrder(
                        "document-ready",
                        "document-ready-dlq",
                        "document-deleted",
                        "document-deleted-dlq");
    }

    @Test
    void reportsUnknownUntilTheFirstCheck() {
        new QueueDepthMetrics(sqsClient, properties(), registry, "-dlq");

        assertThat(size("document-ready", QueueDepthMetrics.STATE_WAITING)).isEqualTo(-1);
        verify(sqsClient, never()).getQueueAttributes(any(GetQueueAttributesRequest.class));
    }

    @Test
    void publishesWaitingAndInFlightCounts() {
        QueueDepthMetrics metrics =
                new QueueDepthMetrics(sqsClient, properties(), registry, "-dlq");

        metrics.refresh();

        assertThat(size("document-ready", QueueDepthMetrics.STATE_WAITING)).isEqualTo(40);
        assertThat(size("document-ready", QueueDepthMetrics.STATE_IN_FLIGHT)).isEqualTo(3);
        assertThat(size("document-ready-dlq", QueueDepthMetrics.STATE_WAITING)).isEqualTo(2);
    }

    @Test
    void reportsUnknownWhenAQueueCannotBeRead() {
        QueueDepthMetrics metrics =
                new QueueDepthMetrics(sqsClient, properties(), registry, "-dlq");
        metrics.refresh();
        when(sqsClient.getQueueAttributes(any(GetQueueAttributesRequest.class)))
                .thenThrow(QueueDoesNotExistException.builder().message("gone").build());

        metrics.refresh();

        assertThat(size("document-ready", QueueDepthMetrics.STATE_WAITING)).isEqualTo(-1);
        assertThat(size("document-ready", QueueDepthMetrics.STATE_IN_FLIGHT)).isEqualTo(-1);
    }

    @Test
    void skipsDeadLetterQueuesWhenTheSuffixIsBlank() {
        QueueDepthMetrics metrics = new QueueDepthMetrics(sqsClient, properties(), registry, "");

        assertThat(metrics.watchedQueues())
                .noneMatch(name -> name.endsWith("-dlq") && !name.equals("document-ready-dlq"));
    }

    @Test
    void namesAQueueByTheLastPartOfItsAddress() {
        assertThat(QueueDepthMetrics.queueName(BASE + "document-ready"))
                .isEqualTo("document-ready");
    }

    private double size(String queue, String state) {
        return registry.get(QueueDepthMetrics.METRIC)
                .tag(QueueDepthMetrics.QUEUE_TAG, queue)
                .tag(QueueDepthMetrics.STATE_TAG, state)
                .gauge()
                .value();
    }

    private static AwsSqsProperties properties() {
        return new AwsSqsProperties(
                "us-east-1",
                new AwsSqsProperties.Sqs(
                        true,
                        "http://localhost:4566",
                        BASE + "document-ready",
                        "",
                        BASE + "embedding-created",
                        BASE + "document-deleted",
                        BASE + "document-ready-dlq",
                        10,
                        20,
                        300,
                        10,
                        120,
                        3));
    }
}
