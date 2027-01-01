package com.suraj.groundly.embedding.adapter.inbound.sqs;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.embedding.config.AwsSqsProperties;
import com.suraj.groundly.embedding.platform.PlatformConstants;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.task.TaskExecutor;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.ChangeMessageVisibilityRequest;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;

/**
 * Polls one SQS queue and hands each message to {@link #handle}, on the consumer pool. A message
 * that cannot be read goes straight to the dead-letter queue; a failed one is retried with growing
 * delays until its last attempt, when {@link #onLastAttempt} runs and it moves to the dead-letter
 * queue.
 *
 * @param <E> the event the queue carries
 */
public abstract class AbstractSqsQueueListener<E> {

    /** Name of the timer and span recorded for each message. */
    static final String OBSERVATION_NAME = "groundly.sqs.message";

    static final String QUEUE_TAG = "queue";
    static final String DOCUMENT_ID_TAG = "document.id";

    private static final Logger log = LoggerFactory.getLogger(AbstractSqsQueueListener.class);
    private static final int DEFAULT_RECEIVE_COUNT = 1;
    private static final char PATH_SEPARATOR = '/';

    private final SqsClient sqsClient;
    private final AwsSqsProperties properties;
    private final ObjectMapper objectMapper;
    private final TaskExecutor consumerExecutor;
    private final ObservationRegistry observationRegistry;
    private final Class<E> eventType;
    private final AtomicBoolean running = new AtomicBoolean(true);

    protected AbstractSqsQueueListener(
            SqsClient sqsClient,
            AwsSqsProperties properties,
            ObjectMapper objectMapper,
            TaskExecutor consumerExecutor,
            ObservationRegistry observationRegistry,
            Class<E> eventType) {
        this.sqsClient = sqsClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.consumerExecutor = consumerExecutor;
        this.observationRegistry = observationRegistry;
        this.eventType = eventType;
    }

    /** The queue to read, or blank when none is configured. */
    protected abstract String queueUrl();

    /** Does the work for one event. Throwing leaves the message on the queue to be retried. */
    protected abstract void handle(E event);

    protected abstract UUID documentId(E event);

    /** Id that ties the logs of one request together, or null to use the message id. */
    protected abstract String correlationId(E event);

    /** Runs before a message that failed for the last time moves to the dead-letter queue. */
    protected void onLastAttempt(E event, RuntimeException exception) {}

    /** Stops taking new messages; the pool finishes the ones in hand. */
    @PreDestroy
    void stop() {
        running.set(false);
    }

    /** Reads one batch and waits for its messages to be handled. */
    public void poll() {
        if (!running.get()) {
            return;
        }
        String queueUrl = queueUrl();
        if (queueUrl == null || queueUrl.isBlank()) {
            log.warn(
                    "SQS listener enabled but no queue URL is configured for {}",
                    eventType.getSimpleName());
            return;
        }
        ReceiveMessageRequest request =
                ReceiveMessageRequest.builder()
                        .queueUrl(queueUrl)
                        .maxNumberOfMessages(properties.sqs().maxMessages())
                        .waitTimeSeconds(properties.sqs().waitTimeSeconds())
                        .visibilityTimeout(properties.sqs().visibilityTimeoutSeconds())
                        .messageSystemAttributeNames(
                                MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT)
                        .build();
        List<CompletableFuture<Void>> batch =
                sqsClient.receiveMessage(request).messages().stream()
                        .map(
                                message ->
                                        CompletableFuture.runAsync(
                                                () -> handleMessage(queueUrl, message),
                                                consumerExecutor))
                        .toList();
        CompletableFuture.allOf(batch.toArray(CompletableFuture[]::new)).join();
    }

    /** Handles one message inside its own span and timer, tagged with the queue it came from. */
    void handleMessage(String queueUrl, Message message) {
        Observation.createNotStarted(OBSERVATION_NAME, observationRegistry)
                .lowCardinalityKeyValue(QUEUE_TAG, queueName(queueUrl))
                .observe(() -> handleObserved(queueUrl, message));
    }

    static String queueName(String queueUrl) {
        return queueUrl.substring(queueUrl.lastIndexOf(PATH_SEPARATOR) + 1);
    }

    private void handleObserved(String queueUrl, Message message) {
        String messageId = message.messageId();
        E event;
        try {
            event = objectMapper.readValue(message.body(), eventType);
        } catch (JsonProcessingException exception) {
            log.error(
                    "Invalid {} SQS message, releasing it for DLQ redrive: messageId={}",
                    eventType.getSimpleName(),
                    messageId,
                    exception);
            changeVisibility(queueUrl, message, 0);
            return;
        }
        UUID documentId = documentId(event);
        Observation current = observationRegistry.getCurrentObservation();
        if (current != null && documentId != null) {
            current.highCardinalityKeyValue(DOCUMENT_ID_TAG, documentId.toString());
        }
        String correlationId = correlationId(event);
        MDC.put(
                PlatformConstants.MDC_CORRELATION_ID,
                correlationId == null ? messageId : correlationId);
        try {
            handle(event);
            sqsClient.deleteMessage(
                    DeleteMessageRequest.builder()
                            .queueUrl(queueUrl)
                            .receiptHandle(message.receiptHandle())
                            .build());
        } catch (RuntimeException exception) {
            onFailure(queueUrl, message, event, exception);
        } finally {
            MDC.remove(PlatformConstants.MDC_CORRELATION_ID);
        }
    }

    private void onFailure(String queueUrl, Message message, E event, RuntimeException exception) {
        UUID documentId = documentId(event);
        String messageId = message.messageId();
        String eventName = eventType.getSimpleName();
        int receiveCount = receiveCount(message);
        int maxReceiveCount = properties.sqs().maxReceiveCount();
        if (receiveCount >= maxReceiveCount) {
            log.error(
                    "{} message failed on its last attempt, it moves to the DLQ:"
                            + " documentId={} messageId={} attempts={}",
                    eventName,
                    documentId,
                    messageId,
                    receiveCount,
                    exception);
            onLastAttempt(event, exception);
            changeVisibility(queueUrl, message, 0);
            return;
        }
        int delay =
                RetryBackoff.delaySeconds(
                        receiveCount,
                        properties.sqs().retryBaseDelaySeconds(),
                        properties.sqs().retryMaxDelaySeconds());
        log.warn(
                "{} processing failed, retrying in {}s: documentId={} messageId={}"
                        + " attempt={}/{}",
                eventName,
                delay,
                documentId,
                messageId,
                receiveCount,
                maxReceiveCount,
                exception);
        changeVisibility(queueUrl, message, delay);
    }

    private void changeVisibility(String queueUrl, Message message, int seconds) {
        try {
            sqsClient.changeMessageVisibility(
                    ChangeMessageVisibilityRequest.builder()
                            .queueUrl(queueUrl)
                            .receiptHandle(message.receiptHandle())
                            .visibilityTimeout(seconds)
                            .build());
        } catch (RuntimeException exception) {
            String messageId = message.messageId();
            log.warn(
                    "Could not change message visibility, SQS will use the queue timeout:"
                            + " messageId={}",
                    messageId,
                    exception);
        }
    }

    private static int receiveCount(Message message) {
        String value =
                message.attributes().get(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT);
        if (value == null) {
            return DEFAULT_RECEIVE_COUNT;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            return DEFAULT_RECEIVE_COUNT;
        }
    }
}
