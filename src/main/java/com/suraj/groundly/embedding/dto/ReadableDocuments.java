package com.suraj.groundly.embedding.dto;

import java.util.List;
import java.util.UUID;

/** Documents sent to, and returned by, the processing service's readable-documents check. */
public record ReadableDocuments(List<UUID> documentIds) {

    public ReadableDocuments {
        documentIds = documentIds == null ? List.of() : List.copyOf(documentIds);
    }
}
