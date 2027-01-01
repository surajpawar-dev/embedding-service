package com.suraj.groundly.embedding.adapter.inbound.sqs;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.suraj.groundly.embedding.config.AwsSqsProperties;
import com.suraj.groundly.embedding.port.inbound.RemoveDocumentEmbeddingsUseCase;
import io.micrometer.observation.ObservationRegistry;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.SyncTaskExecutor;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.ChangeMessageVisibilityRequest;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;

class DocumentDeletedSqsListenerTest {

    private static final String QUEUE = "http://localhost:4566/000000000000/document-deleted";
    private static final UUID DOCUMENT_ID = UUID.randomUUID();

    private final SqsClient sqsClient = mock(SqsClient.class);
    private final RemoveDocumentEmbeddingsUseCase useCase =
            mock(RemoveDocumentEmbeddingsUseCase.class);

    private DocumentDeletedSqsListener listener(String queueUrl) {
        var sqs =
                new AwsSqsProperties.Sqs(
                        true, null, null, null, null, queueUrl, null, 10, 0, 300, 10, 120, 5);
        return new DocumentDeletedSqsListener(
                sqsClient,
                new AwsSqsProperties("us-east-1", sqs),
                new ObjectMapper().registerModule(new JavaTimeModule()),
                useCase,
                new SyncTaskExecutor(),
                ObservationRegistry.create());
    }

    @Test
    void aPolledEventRemovesTheDocumentAndIsDeleted() {
        when(sqsClient.receiveMessage(any(ReceiveMessageRequest.class)))
                .thenReturn(ReceiveMessageResponse.builder().messages(message(1)).build());

        listener(QUEUE).poll();

        verify(useCase).removeDocument(DOCUMENT_ID);
        verify(sqsClient).deleteMessage(any(DeleteMessageRequest.class));
    }

    @Test
    void aFailedRemovalIsRetriedLater() {
        doThrow(new IllegalStateException("opensearch down")).when(useCase).removeDocument(any());

        listener(QUEUE).handleMessage(QUEUE, message(2));

        verify(sqsClient, never()).deleteMessage(any(DeleteMessageRequest.class));
        verify(sqsClient).changeMessageVisibility(any(ChangeMessageVisibilityRequest.class));
    }

    @Test
    void theLastFailedAttemptMovesToTheDeadLetterQueue() {
        doThrow(new IllegalStateException("opensearch down")).when(useCase).removeDocument(any());

        listener(QUEUE).handleMessage(QUEUE, message(5));

        verify(sqsClient).changeMessageVisibility(any(ChangeMessageVisibilityRequest.class));
    }

    @Test
    void nothingIsReadWithoutAQueue() {
        listener(" ").poll();

        verifyNoInteractions(sqsClient);
    }

    @Test
    void aStoppedListenerReadsNothing() {
        DocumentDeletedSqsListener listener = listener(QUEUE);
        listener.stop();

        listener.poll();

        verifyNoInteractions(sqsClient);
    }

    private static Message message(int receiveCount) {
        String body =
                """
                {"documentId":"%s","ownerId":"user-1","deletedAt":"2026-12-31T10:00:00Z"}
                """
                        .formatted(DOCUMENT_ID);
        return Message.builder()
                .messageId("m-" + receiveCount)
                .receiptHandle("r")
                .body(body)
                .attributes(
                        Map.of(
                                MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT,
                                String.valueOf(receiveCount)))
                .build();
    }
}
