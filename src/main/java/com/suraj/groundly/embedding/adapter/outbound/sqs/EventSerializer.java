package com.suraj.groundly.embedding.adapter.outbound.sqs;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.embedding.config.AwsSqsProperties;
import com.suraj.groundly.embedding.event.EmbeddingCreatedEvent;
import com.suraj.groundly.embedding.exception.EventPublishException;
import org.springframework.stereotype.Component;

/** Turns an embedding-created event into its queue message and finds the queue. */
@Component
public class EventSerializer {

    private final ObjectMapper objectMapper;
    private final AwsSqsProperties properties;

    public EventSerializer(ObjectMapper objectMapper, AwsSqsProperties properties) {
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public String toJson(EmbeddingCreatedEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException exception) {
            throw new EventPublishException(
                    "Failed to serialize embedding-created event", exception);
        }
    }

    public String embeddingCreatedQueueUrl() {
        String queueUrl = properties.sqs().embeddingCreatedQueueUrl();
        if (queueUrl == null || queueUrl.isBlank()) {
            throw new EventPublishException(
                    "EMBEDDING_CREATED_QUEUE_URL must be configured when event-publisher.mode=sqs");
        }
        return queueUrl;
    }
}
