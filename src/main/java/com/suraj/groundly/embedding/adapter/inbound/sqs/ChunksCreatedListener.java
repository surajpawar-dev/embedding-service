package com.suraj.groundly.embedding.adapter.inbound.sqs;

import com.suraj.groundly.embedding.event.ChunksCreatedEvent;
import com.suraj.groundly.embedding.port.inbound.HandleChunksCreatedEventUseCase;
import org.springframework.stereotype.Component;

@Component
public class ChunksCreatedListener {

    private final HandleChunksCreatedEventUseCase handleChunksCreatedEventUseCase;

    public ChunksCreatedListener(HandleChunksCreatedEventUseCase handleChunksCreatedEventUseCase) {
        this.handleChunksCreatedEventUseCase = handleChunksCreatedEventUseCase;
    }

    public void onMessage(ChunksCreatedEvent event) {
        handleChunksCreatedEventUseCase.handle(event);
    }
}
