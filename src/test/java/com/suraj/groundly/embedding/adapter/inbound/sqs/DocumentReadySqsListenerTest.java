package com.suraj.groundly.embedding.adapter.inbound.sqs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.suraj.groundly.embedding.config.AwsSqsProperties;
import com.suraj.groundly.embedding.config.EmbeddingProperties;
import com.suraj.groundly.embedding.domain.EmbeddingStatus;
import com.suraj.groundly.embedding.event.EmbeddingCreatedEvent;
import com.suraj.groundly.embedding.mapper.EmbeddingEventMapper;
import com.suraj.groundly.embedding.port.inbound.StartDocumentEmbeddingUseCase;
import com.suraj.groundly.embedding.port.outbound.EventPublisherPort;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.task.SyncTaskExecutor;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.ChangeMessageVisibilityRequest;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;

class DocumentReadySqsListenerTest {

    private static final String QUEUE = "http://localhost:4566/000000000000/document-ready";
    private static final UUID DOCUMENT_ID = UUID.randomUUID();

    private SqsClient sqsClient;
    private StartDocumentEmbeddingUseCase useCase;
    private EventPublisherPort publisher;
    private DocumentReadySqsListener listener;
    private final List<Observation.Context> observed = new ArrayList<>();
    private final ObservationRegistry observations = ObservationRegistry.create();

    @BeforeEach
    void setUp() {
        observations
                .observationConfig()
                .observationHandler(
                        new ObservationHandler<>() {
                            @Override
                            public void onStop(Observation.Context context) {
                                observed.add(context);
                            }

                            @Override
                            public boolean supportsContext(Observation.Context context) {
                                return true;
                            }
                        });
        sqsClient = mock(SqsClient.class);
        useCase = mock(StartDocumentEmbeddingUseCase.class);
        publisher = mock(EventPublisherPort.class);
        var sqs =
                new AwsSqsProperties.Sqs(
                        true, null, QUEUE, null, "created", null, null, 10, 0, 300, 10, 120, 5);
        var embedding =
                new EmbeddingProperties(
                        "mock", "nomic-embed-text", 768, 32, 1, 10, Duration.ofSeconds(5));
        listener =
                new DocumentReadySqsListener(
                        sqsClient,
                        new AwsSqsProperties("us-east-1", sqs),
                        new ObjectMapper().registerModule(new JavaTimeModule()),
                        useCase,
                        publisher,
                        new EmbeddingEventMapper(),
                        embedding,
                        new SyncTaskExecutor(),
                        observations);
    }

    @Test
    void deletesTheMessageWhenTheJobSucceeds() {
        listener.handleMessage(QUEUE, message(1));

        verify(sqsClient).deleteMessage(any(DeleteMessageRequest.class));
        verify(sqsClient, never())
                .changeMessageVisibility(any(ChangeMessageVisibilityRequest.class));
    }

    @Test
    void eachMessageIsObservedWithItsQueueAndDocument() {
        listener.handleMessage(QUEUE, message(1));

        assertThat(observed).singleElement().satisfies(this::isTheDocumentReadyMessage);
        assertThat(DocumentReadySqsListener.queueName("plain")).isEqualTo("plain");
    }

    private void isTheDocumentReadyMessage(Observation.Context context) {
        assertThat(context.getName()).isEqualTo(DocumentReadySqsListener.OBSERVATION_NAME);
        assertThat(context.getLowCardinalityKeyValue(DocumentReadySqsListener.QUEUE_TAG).getValue())
                .isEqualTo("document-ready");
        assertThat(
                        context.getHighCardinalityKeyValue(DocumentReadySqsListener.DOCUMENT_ID_TAG)
                                .getValue())
                .isEqualTo(DOCUMENT_ID.toString());
    }

    @Test
    void retriesWithBackoffInsteadOfTheFullVisibilityTimeout() {
        doThrow(new IllegalStateException("ollama down")).when(useCase).handleDocumentReady(any());

        listener.handleMessage(QUEUE, message(2));

        assertThat(visibilitySet()).isEqualTo(20);
        verify(publisher, never()).publish(any());
        verify(sqsClient, never()).deleteMessage(any(DeleteMessageRequest.class));
    }

    @Test
    void publishesAFailedEventOnTheLastAttempt() {
        doThrow(new IllegalStateException("ollama down")).when(useCase).handleDocumentReady(any());

        listener.handleMessage(QUEUE, message(5));

        ArgumentCaptor<EmbeddingCreatedEvent> event =
                ArgumentCaptor.forClass(EmbeddingCreatedEvent.class);
        verify(publisher).publish(event.capture());
        assertThat(event.getValue().documentId()).isEqualTo(DOCUMENT_ID);
        assertThat(event.getValue().status()).isEqualTo(EmbeddingStatus.FAILED);
        assertThat(event.getValue().errorMessage()).isEqualTo("ollama down");
        assertThat(visibilitySet()).isZero();
    }

    @Test
    void releasesUnreadableMessagesStraightAway() {
        listener.handleMessage(
                QUEUE, Message.builder().messageId("m").receiptHandle("r").body("{bad").build());

        assertThat(visibilitySet()).isZero();
        verify(useCase, never()).handleDocumentReady(any());
    }

    private int visibilitySet() {
        ArgumentCaptor<ChangeMessageVisibilityRequest> request =
                ArgumentCaptor.forClass(ChangeMessageVisibilityRequest.class);
        verify(sqsClient).changeMessageVisibility(request.capture());
        return request.getValue().visibilityTimeout();
    }

    private static Message message(int receiveCount) {
        String body =
                """
                {"documentId":"%s","checksum":"abc","chunkCount":3,"readyAt":"2026-12-31T10:00:00Z"}
                """
                        .formatted(DOCUMENT_ID);
        return Message.builder()
                .messageId("m-" + receiveCount)
                .receiptHandle("r-" + receiveCount)
                .body(body)
                .attributes(
                        Map.of(
                                MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT,
                                String.valueOf(receiveCount)))
                .build();
    }
}
