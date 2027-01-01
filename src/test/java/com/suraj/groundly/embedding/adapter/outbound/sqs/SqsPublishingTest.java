package com.suraj.groundly.embedding.adapter.outbound.sqs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.suraj.groundly.embedding.adapter.outbound.outbox.TestEvents;
import com.suraj.groundly.embedding.config.AwsSqsProperties;
import com.suraj.groundly.embedding.event.EmbeddingCreatedEvent;
import com.suraj.groundly.embedding.exception.EventPublishException;
import com.suraj.groundly.embedding.platform.outbox.MessageSender;
import org.junit.jupiter.api.Test;

class SqsPublishingTest {

    private static AwsSqsProperties properties(String queueUrl) {
        return new AwsSqsProperties(
                "us-east-1",
                new AwsSqsProperties.Sqs(
                        false, null, null, null, queueUrl, null, null, 10, 20, 300, 10, 120, 5));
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
        MessageSender sender = mock(MessageSender.class);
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
