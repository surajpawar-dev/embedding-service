package com.suraj.rag.embedding.adapter.inbound.sqs;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.rag.embedding.config.AwsSqsProperties;
import com.suraj.rag.embedding.config.EmbeddingProperties;
import com.suraj.rag.embedding.event.DocumentReadyEvent;
import com.suraj.rag.embedding.mapper.EmbeddingEventMapper;
import com.suraj.rag.embedding.port.inbound.StartDocumentEmbeddingUseCase;
import com.suraj.rag.embedding.port.outbound.EventPublisherPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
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
 * <p>When a job fails the message is hidden again with an exponential backoff (see {@link
 * RetryBackoff}) instead of the full visibility timeout. On the last allowed receive the listener
 * also publishes a FAILED embedding-created event, so the processing service marks the document as
 * failed while SQS moves the message to the dead-letter queue.
 */
@Component
@ConditionalOnProperty(prefix = "aws.sqs", name = "listener-enabled", havingValue = "true")
public class DocumentReadySqsListener {

    private static final Logger log = LoggerFactory.getLogger(DocumentReadySqsListener.class);

    private final SqsClient sqsClient;
    private final AwsSqsProperties properties;
    private final ObjectMapper objectMapper;
    private final StartDocumentEmbeddingUseCase startDocumentEmbeddingUseCase;
    private final EventPublisherPort eventPublisherPort;
    private final EmbeddingEventMapper eventMapper;
    private final EmbeddingProperties embeddingProperties;

    public DocumentReadySqsListener(
            SqsClient sqsClient,
            AwsSqsProperties properties,
            ObjectMapper objectMapper,
            StartDocumentEmbeddingUseCase startDocumentEmbeddingUseCase,
            EventPublisherPort eventPublisherPort,
            EmbeddingEventMapper eventMapper,
            EmbeddingProperties embeddingProperties) {
        this.sqsClient = sqsClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.startDocumentEmbeddingUseCase = startDocumentEmbeddingUseCase;
        this.eventPublisherPort = eventPublisherPort;
        this.eventMapper = eventMapper;
        this.embeddingProperties = embeddingProperties;
    }

    @Scheduled(fixedDelayString = "${aws.sqs.poll-delay-ms:1000}")
    public void poll() {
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
        for (Message message : sqsClient.receiveMessage(request).messages()) {
            handleMessage(queueUrl, message);
        }
    }

    void handleMessage(String queueUrl, Message message) {
        DocumentReadyEvent event;
        try {
            event = objectMapper.readValue(message.body(), DocumentReadyEvent.class);
        } catch (JsonProcessingException exception) {
            log.error(
                    "Invalid document-ready SQS message, releasing it for DLQ redrive: messageId={}",
                    message.messageId(),
                    exception);
            changeVisibility(queueUrl, message, 0);
            return;
        }
        try {
            startDocumentEmbeddingUseCase.handleDocumentReady(event);
            sqsClient.deleteMessage(
                    DeleteMessageRequest.builder()
                            .queueUrl(queueUrl)
                            .receiptHandle(message.receiptHandle())
                            .build());
        } catch (RuntimeException exception) {
            onFailure(queueUrl, message, event, exception);
        }
    }

    private void onFailure(
            String queueUrl,
            Message message,
            DocumentReadyEvent event,
            RuntimeException exception) {
        int receiveCount = receiveCount(message);
        int maxReceiveCount = properties.sqs().maxReceiveCount();
        if (receiveCount >= maxReceiveCount) {
            log.error(
                    "Document-ready message failed on its last attempt, it moves to the DLQ: documentId={} messageId={} attempts={}",
                    event.documentId(),
                    message.messageId(),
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
                "Document-ready processing failed, retrying in {}s: documentId={} messageId={} attempt={}/{}",
                delay,
                event.documentId(),
                message.messageId(),
                receiveCount,
                maxReceiveCount,
                exception);
        changeVisibility(queueUrl, message, delay);
    }

    private void publishFailure(DocumentReadyEvent event, RuntimeException exception) {
        try {
            eventPublisherPort.publish(
                    eventMapper.toFailedEvent(
                            event.documentId(),
                            embeddingProperties.model(),
                            embeddingProperties.dimension(),
                            String.valueOf(exception.getMessage())));
        } catch (RuntimeException publishException) {
            log.error(
                    "Could not publish the failed embedding event: documentId={}",
                    event.documentId(),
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
            log.warn(
                    "Could not change message visibility, SQS will use the queue timeout: messageId={}",
                    message.messageId(),
                    exception);
        }
    }

    private static int receiveCount(Message message) {
        String value =
                message.attributes().get(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT);
        if (value == null) {
            return 1;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            return 1;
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
