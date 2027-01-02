package com.suraj.groundly.embedding.adapter.inbound.sqs;

import com.suraj.groundly.embedding.config.AwsSqsProperties;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesRequest;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;

/**
 * Publishes how many messages wait in each queue this service reads, so an alert can fire when a
 * queue keeps growing or a dead-letter queue gets anything at all. Each queue's dead-letter queue
 * is its name plus the dead-letter suffix ({@code -dlq} unless set), as the setup scripts create
 * them.
 */
@Component
@ConditionalOnProperty(prefix = "aws.sqs", name = "listener-enabled", havingValue = "true")
public class QueueDepthMetrics {

    static final String METRIC = "groundly.sqs.queue.messages";
    static final String QUEUE_TAG = "queue";
    static final String STATE_TAG = "state";
    static final String STATE_WAITING = "waiting";
    static final String STATE_IN_FLIGHT = "in_flight";
    static final long UNKNOWN = -1;

    private static final Logger log = LoggerFactory.getLogger(QueueDepthMetrics.class);
    private static final char PATH_SEPARATOR = '/';

    private final SqsClient sqsClient;
    private final List<Watched> watched = new ArrayList<>();

    public QueueDepthMetrics(
            SqsClient sqsClient,
            AwsSqsProperties properties,
            MeterRegistry registry,
            @Value("${aws.sqs.dead-letter-suffix:-dlq}") String deadLetterSuffix) {
        this.sqsClient = sqsClient;
        Stream.of(
                        properties.sqs().documentReadyQueueUrl(),
                        properties.sqs().chunksCreatedQueueUrl(),
                        properties.sqs().documentDeletedQueueUrl(),
                        properties.sqs().deadLetterQueueUrl())
                .filter(Objects::nonNull)
                .filter(url -> !url.isBlank())
                .flatMap(url -> withDeadLetter(url, deadLetterSuffix))
                .distinct()
                .forEach(url -> watched.add(register(url, registry)));
    }

    private static Stream<String> withDeadLetter(String url, String suffix) {
        if (suffix == null || suffix.isBlank() || url.endsWith(suffix)) {
            return Stream.of(url);
        }
        return Stream.of(url, url + suffix);
    }

    private static Watched register(String url, MeterRegistry registry) {
        String name = queueName(url);
        AtomicLong waiting = new AtomicLong(UNKNOWN);
        AtomicLong inFlight = new AtomicLong(UNKNOWN);
        gauge(registry, name, STATE_WAITING, waiting);
        gauge(registry, name, STATE_IN_FLIGHT, inFlight);
        return new Watched(url, name, waiting, inFlight);
    }

    private static void gauge(
            MeterRegistry registry, String queue, String state, AtomicLong value) {
        Gauge.builder(METRIC, value, AtomicLong::get)
                .description("Messages in the queue; -1 when the last check failed")
                .tag(QUEUE_TAG, queue)
                .tag(STATE_TAG, state)
                .register(registry);
    }

    @Scheduled(
            fixedDelayString = "${aws.sqs.depth-check-ms:60000}",
            initialDelayString = "${aws.sqs.depth-check-ms:60000}")
    public void refresh() {
        watched.forEach(this::refresh);
    }

    private void refresh(Watched queue) {
        try {
            Map<QueueAttributeName, String> attributes =
                    sqsClient
                            .getQueueAttributes(
                                    GetQueueAttributesRequest.builder()
                                            .queueUrl(queue.url())
                                            .attributeNames(
                                                    QueueAttributeName
                                                            .APPROXIMATE_NUMBER_OF_MESSAGES,
                                                    QueueAttributeName
                                                            .APPROXIMATE_NUMBER_OF_MESSAGES_NOT_VISIBLE)
                                            .build())
                            .attributes();
            queue.waiting()
                    .set(count(attributes, QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES));
            queue.inFlight()
                    .set(
                            count(
                                    attributes,
                                    QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES_NOT_VISIBLE));
        } catch (SdkException exception) {
            log.warn(
                    "Could not read the size of queue {}: {}",
                    queue.name(),
                    exception.getMessage());
            queue.waiting().set(UNKNOWN);
            queue.inFlight().set(UNKNOWN);
        }
    }

    private static long count(Map<QueueAttributeName, String> attributes, QueueAttributeName key) {
        String value = attributes.get(key);
        if (value == null) {
            return UNKNOWN;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException exception) {
            return UNKNOWN;
        }
    }

    static String queueName(String url) {
        return url.substring(url.lastIndexOf(PATH_SEPARATOR) + 1);
    }

    List<String> watchedQueues() {
        return watched.stream().map(Watched::name).toList();
    }

    private record Watched(String url, String name, AtomicLong waiting, AtomicLong inFlight) {}
}
