package com.suraj.groundly.embedding.adapter.inbound.sqs;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.embedding.config.AwsSqsProperties;
import com.suraj.groundly.embedding.config.SqsConsumerConfig;
import com.suraj.groundly.embedding.event.DocumentDeletedEvent;
import com.suraj.groundly.embedding.port.inbound.RemoveDocumentEmbeddingsUseCase;
import io.micrometer.observation.ObservationRegistry;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;

/** Removes a deleted document's vectors from the search index. */
@Component
@ConditionalOnProperty(prefix = "aws.sqs", name = "listener-enabled", havingValue = "true")
public class DocumentDeletedSqsListener extends AbstractSqsQueueListener<DocumentDeletedEvent> {

    private final AwsSqsProperties properties;
    private final RemoveDocumentEmbeddingsUseCase removeDocumentEmbeddingsUseCase;

    public DocumentDeletedSqsListener(
            SqsClient sqsClient,
            AwsSqsProperties properties,
            ObjectMapper objectMapper,
            RemoveDocumentEmbeddingsUseCase removeDocumentEmbeddingsUseCase,
            @Qualifier(SqsConsumerConfig.CONSUMER_EXECUTOR) TaskExecutor consumerExecutor,
            ObservationRegistry observationRegistry) {
        super(
                sqsClient,
                properties,
                objectMapper,
                consumerExecutor,
                observationRegistry,
                DocumentDeletedEvent.class);
        this.properties = properties;
        this.removeDocumentEmbeddingsUseCase = removeDocumentEmbeddingsUseCase;
    }

    @Override
    @Scheduled(fixedDelayString = "${aws.sqs.poll-delay-ms:1000}")
    public void poll() {
        super.poll();
    }

    @Override
    protected String queueUrl() {
        String queueUrl = properties.sqs().documentDeletedQueueUrl();
        return queueUrl == null ? "" : queueUrl;
    }

    @Override
    protected void handle(DocumentDeletedEvent event) {
        removeDocumentEmbeddingsUseCase.removeDocument(event.documentId());
    }

    @Override
    protected UUID documentId(DocumentDeletedEvent event) {
        return event.documentId();
    }

    @Override
    protected String correlationId(DocumentDeletedEvent event) {
        return event.correlationId();
    }
}
