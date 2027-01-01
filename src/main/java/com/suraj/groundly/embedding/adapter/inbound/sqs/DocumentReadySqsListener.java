package com.suraj.groundly.embedding.adapter.inbound.sqs;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.embedding.config.AwsSqsProperties;
import com.suraj.groundly.embedding.config.EmbeddingProperties;
import com.suraj.groundly.embedding.config.SqsConsumerConfig;
import com.suraj.groundly.embedding.event.DocumentReadyEvent;
import com.suraj.groundly.embedding.mapper.EmbeddingEventMapper;
import com.suraj.groundly.embedding.port.inbound.StartDocumentEmbeddingUseCase;
import com.suraj.groundly.embedding.port.outbound.EventPublisherPort;
import io.micrometer.observation.ObservationRegistry;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;

/** Starts embedding a document once the processing service says its chunks are ready. */
@Component
@ConditionalOnProperty(prefix = "aws.sqs", name = "listener-enabled", havingValue = "true")
public class DocumentReadySqsListener extends AbstractSqsQueueListener<DocumentReadyEvent> {

    private static final Logger log = LoggerFactory.getLogger(DocumentReadySqsListener.class);

    private final AwsSqsProperties properties;
    private final StartDocumentEmbeddingUseCase startDocumentEmbeddingUseCase;
    private final EventPublisherPort eventPublisherPort;
    private final EmbeddingEventMapper eventMapper;
    private final EmbeddingProperties embeddingProperties;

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
        super(
                sqsClient,
                properties,
                objectMapper,
                consumerExecutor,
                observationRegistry,
                DocumentReadyEvent.class);
        this.properties = properties;
        this.startDocumentEmbeddingUseCase = startDocumentEmbeddingUseCase;
        this.eventPublisherPort = eventPublisherPort;
        this.eventMapper = eventMapper;
        this.embeddingProperties = embeddingProperties;
    }

    @Override
    @Scheduled(fixedDelayString = "${aws.sqs.poll-delay-ms:1000}")
    public void poll() {
        super.poll();
    }

    @Override
    protected String queueUrl() {
        String queueUrl = properties.sqs().documentReadyQueueUrl();
        if (queueUrl == null || queueUrl.isBlank()) {
            queueUrl = properties.sqs().chunksCreatedQueueUrl();
        }
        return queueUrl == null ? "" : queueUrl;
    }

    @Override
    protected void handle(DocumentReadyEvent event) {
        startDocumentEmbeddingUseCase.handleDocumentReady(event);
    }

    @Override
    protected UUID documentId(DocumentReadyEvent event) {
        return event.documentId();
    }

    @Override
    protected String correlationId(DocumentReadyEvent event) {
        return event.correlationId();
    }

    /** Tells the processing service the document will not be embedded. */
    @Override
    protected void onLastAttempt(DocumentReadyEvent event, RuntimeException exception) {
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
}
