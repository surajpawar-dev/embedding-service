package com.suraj.rag.embedding.adapter.inbound.sqs;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.rag.embedding.config.AwsSqsProperties;
import com.suraj.rag.embedding.config.EmbeddingProperties;
import com.suraj.rag.embedding.config.SqsConsumerConfig;
import com.suraj.rag.embedding.event.DocumentReadyEvent;
import com.suraj.rag.embedding.mapper.EmbeddingEventMapper;
import com.suraj.rag.embedding.platform.PlatformConstants;
import com.suraj.rag.embedding.port.inbound.StartDocumentEmbeddingUseCase;
import com.suraj.rag.embedding.port.outbound.EventPublisherPort;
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
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.ChangeMessageVisibilityRequest;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;

/**
 * Polls the document-ready queue and starts an embedding job for each message.
 *
 * <p>Each batch is handled in parallel on a bounded pool and the next poll waits until the batch is
 * done, so no more messages are taken than the pool can work on. When a job fails the message is
 * hidden again with an exponential backoff (see {@link RetryBackoff}). On the last allowed receive
 * the listener also publishes a FAILED embedding-created event, so the processing service marks the
 * document as failed while SQS moves the message to the dead-letter queue.
 */
@Component
@ConditionalOnProperty(prefix = "aws.sqs", name = "listener-enabled", havingValue = "true")
public class DocumentReadySqsListener {

    private static final Logger log = LoggerFactory.getLogger(DocumentReadySqsListener.class);
    private static final int DEFAULT_RECEIVE_COUNT = 1;
    private static final char PATH_SEPARATOR = '/';

    /** Name of the timer and span recorded for each message. */
    static final String OBSERVATION_NAME = "rag.sqs.message";

    static final String QUEUE_TAG = "queue";
    static final String DOCUMENT_ID_TAG = "document.id";

    private final SqsClient sqsClient;
    private final AwsSqsProperties properties;
    private final ObjectMapper objectMapper;
    private final StartDocumentEmbeddingUseCase startDocumentEmbeddingUseCase;
    private final EventPublisherPort eventPublisherPort;
    private final EmbeddingEventMapper eventMapper;
    private final EmbeddingProperties embeddingProperties;
    private final TaskExecutor consumerExecutor;
    private final ObservationRegistry observationRegistry;
    private final AtomicBoolean running = new AtomicBoolean(true);

    @SuppressWarnings("java:S107") // constructor injection of the listener's collaborators
    public DocumentReadySqsListener(
            SqsClient sqsClient,
            AwsSqsProperties properties,
            ObjectMapper objectMapper,
            StartDocumentEmbeddingUseCase startDocumentEmbeddingUseCase,
            EventPublisherPort eventPublisherPort,
            EmbeddingEventMapper eventMapper,
            EmbeddingProperties embeddingProperties,
            @Qualifier(SqsConsumerConfig.CONSUMER_EXECUTOR) TaskExecutor consumerExecutor,
            ObservationRegistry observationRegistry) {
        this.sqsClient = sqsClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.startDocumentEmbeddingUseCase = startDocumentEmbeddingUseCase;
        this.eventPublisherPort = eventPublisherPort;
        this.eventMapper = eventMapper;
        this.embeddingProperties = embeddingProperties;
        this.consumerExecutor = consumerExecutor;
        this.observationRegistry = observationRegistry;
    }

    /** Stops taking new messages; the pool finishes the ones in hand. */
    @PreDestroy
    void stop() {
        running.set(false);
    }

    @Scheduled(fixedDelayString = "${aws.sqs.poll-delay-ms:1000}")
    public void poll() {
        if (!running.get()) {
            return;
        }
        String queueUrl = documentReadyQueueUrl();
        if (queueUrl.isBlank()) {
            log.warn("SQS listener enabled but no document-ready queue URL is configured");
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
        DocumentReadyEvent event;
        try {
            event = objectMapper.readValue(message.body(), DocumentReadyEvent.class);
        } catch (JsonProcessingException exception) {
            log.error(
                    "Invalid document-ready SQS message, releasing it for DLQ redrive: messageId={}",
                    messageId,
                    exception);
            changeVisibility(queueUrl, message, 0);
            return;
        }
        Observation current = observationRegistry.getCurrentObservation();
        if (current != null && event.documentId() != null) {
            current.highCardinalityKeyValue(DOCUMENT_ID_TAG, event.documentId().toString());
        }
        MDC.put(
                PlatformConstants.MDC_CORRELATION_ID,
                event.correlationId() == null ? messageId : event.correlationId());
        try {
            startDocumentEmbeddingUseCase.handleDocumentReady(event);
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

    private void onFailure(
            String queueUrl,
            Message message,
            DocumentReadyEvent event,
            RuntimeException exception) {
        UUID documentId = event.documentId();
        String messageId = message.messageId();
        int receiveCount = receiveCount(message);
        int maxReceiveCount = properties.sqs().maxReceiveCount();
        if (receiveCount >= maxReceiveCount) {
            log.error(
                    "Document-ready message failed on its last attempt, it moves to the DLQ:"
                            + " documentId={} messageId={} attempts={}",
                    documentId,
                    messageId,
                    receiveCount,
                    exception);
            publishFailure(event, exception);
            changeVisibility(queueUrl, message, 0);
            return;
        }
        int delay =
                RetryBackoff.delaySeconds(
                        receiveCount,
                        properties.sqs().retryBaseDelaySeconds(),
                        properties.sqs().retryMaxDelaySeconds());
        log.warn(
                "Document-ready processing failed, retrying in {}s: documentId={} messageId={}"
                        + " attempt={}/{}",
                delay,
                documentId,
                messageId,
                receiveCount,
                maxReceiveCount,
                exception);
        changeVisibility(queueUrl, message, delay);
    }

    private void publishFailure(DocumentReadyEvent event, RuntimeException exception) {
        UUID documentId = event.documentId();
        try {
            eventPublisherPort.publish(
                    eventMapper.toFailedEvent(
                            documentId,
                            embeddingProperties.model(),
                            embeddingProperties.dimension(),
                            String.valueOf(exception.getMessage())));
        } catch (RuntimeException publishException) {
            log.error(
                    "Could not publish the failed embedding event: documentId={}",
                    documentId,
                    publishException);
        }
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

    private String documentReadyQueueUrl() {
        String queueUrl = properties.sqs().documentReadyQueueUrl();
        if (queueUrl == null || queueUrl.isBlank()) {
            queueUrl = properties.sqs().chunksCreatedQueueUrl();
        }
        return queueUrl == null ? "" : queueUrl;
    }
}
