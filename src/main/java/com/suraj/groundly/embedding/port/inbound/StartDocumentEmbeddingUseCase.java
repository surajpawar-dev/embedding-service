package com.suraj.groundly.embedding.port.inbound;

import com.suraj.groundly.embedding.dto.DocumentEmbeddingResponse;
import com.suraj.groundly.embedding.event.DocumentReadyEvent;
import java.util.UUID;

public interface StartDocumentEmbeddingUseCase {
    DocumentEmbeddingResponse start(UUID documentId);

    DocumentEmbeddingResponse handleDocumentReady(DocumentReadyEvent event);
}
