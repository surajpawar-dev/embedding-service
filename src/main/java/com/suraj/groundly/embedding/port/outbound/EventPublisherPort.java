package com.suraj.groundly.embedding.port.outbound;

import com.suraj.groundly.embedding.event.EmbeddingCreatedEvent;

public interface EventPublisherPort {
    void publish(EmbeddingCreatedEvent event);
}
