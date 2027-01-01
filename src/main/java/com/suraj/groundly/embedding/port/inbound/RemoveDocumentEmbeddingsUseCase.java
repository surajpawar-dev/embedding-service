package com.suraj.groundly.embedding.port.inbound;

import java.util.UUID;

public interface RemoveDocumentEmbeddingsUseCase {

    /**
     * Removes every vector and embedding record of a deleted document. Removing a document that has
     * none succeeds, so a repeated event does no harm.
     */
    void removeDocument(UUID documentId);
}
