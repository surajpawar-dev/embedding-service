package com.suraj.groundly.embedding.port.inbound;

import com.suraj.groundly.embedding.event.ChunksCreatedEvent;

public interface HandleChunksCreatedEventUseCase {
    void handle(ChunksCreatedEvent event);
}
