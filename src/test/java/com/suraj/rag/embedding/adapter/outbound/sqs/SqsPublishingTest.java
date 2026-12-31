package com.suraj.rag.embedding.adapter.outbound.sqs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.suraj.rag.embedding.adapter.outbound.outbox.TestEvents;
import com.suraj.rag.embedding.config.AwsSqsProperties;
import com.suraj.rag.embedding.event.EmbeddingCreatedEvent;
import com.suraj.rag.embedding.exception.EventPublishException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

class SqsPublishingTest {

    private static AwsSqsProperties properties(String queueUrl) {
        return new AwsSqsProperties(
                "us-east-1",
                new AwsSqsProperties.Sqs(
                        false, null, null, null, queueUrl, null, 10, 20, 300, 10, 120, 5));
    }

    @Test
    void fifoQueuesGetAGroupAndDeduplicationId() {
        SqsClient client = mock(SqsClient.class);
        new SqsMessageSender(client).send("http://sqs/q.fifo", "{}", "group", "dedupe");

        ArgumentCaptor<SendMessageRequest> request =
                ArgumentCaptor.forClass(SendMessageRequest.class);
        verify(client).sendMessage(request.capture());
        assertThat(request.getValue().messageGroupId()).isEqualTo("group");
        assertThat(request.getValue().messageDeduplicationId()).isEqualTo("dedupe");
    }

    @Test
    void standardQueuesGetNeither() {
        SqsClient client = mock(SqsClient.class);
        new SqsMessageSender(client).send("http://sqs/q", "{}", "group", "dedupe");

        ArgumentCaptor<SendMessageRequest> request =
                ArgumentCaptor.forClass(SendMessageRequest.class);
        verify(client).sendMessage(request.capture());
        assertThat(request.getValue().messageGroupId()).isNull();
        assertThat(request.getValue().messageBody()).isEqualTo("{}");
    }

    @Test
    void serializerWritesJsonAndNeedsAQueue() {
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        EmbeddingCreatedEvent event = TestEvents.embeddingCreated();

        EventSerializer serializer = new EventSerializer(mapper, properties("http://sqs/q"));
        assertThat(serializer.toJson(event)).contains(event.documentId().toString());
        assertThat(serializer.embeddingCreatedQueueUrl()).isEqualTo("http://sqs/q");

        EventSerializer missing = new EventSerializer(mapper, properties(" "));
        assertThatThrownBy(missing::embeddingCreatedQueueUrl)
                .isInstanceOf(EventPublishException.class);
    }

    @Test
    void serializationFailureIsAPublishError() throws JsonProcessingException {
        ObjectMapper mapper = mock(ObjectMapper.class);
        EmbeddingCreatedEvent event = TestEvents.embeddingCreated();
        when(mapper.writeValueAsString(event)).thenThrow(new JsonProcessingException("broken") {});

        EventSerializer serializer = new EventSerializer(mapper, properties("http://sqs/q"));
        assertThatThrownBy(() -> serializer.toJson(event))
                .isInstanceOf(EventPublishException.class);
    }

    @Test
    void directPublisherSendsToTheEmbeddingCreatedQueue() {
        SqsMessageSender sender = mock(SqsMessageSender.class);
        EventSerializer serializer = mock(EventSerializer.class);
        EmbeddingCreatedEvent event = TestEvents.embeddingCreated();
        when(serializer.embeddingCreatedQueueUrl()).thenReturn("http://sqs/q.fifo");
        when(serializer.toJson(event)).thenReturn("{}");

        new SqsEventPublisherAdapter(sender, serializer).publish(event);

        verify(sender)
                .send(
                        "http://sqs/q.fifo",
                        "{}",
                        event.documentId().toString(),
                        event.embeddingJobId().toString());
    }
}
