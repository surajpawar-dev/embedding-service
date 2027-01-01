package com.suraj.groundly.embedding.event;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;

public record DocumentReadyEvent(
        @NotNull UUID documentId,
        @NotBlank String checksum,
        @Min(0) int chunkCount,
        @NotNull Instant readyAt,
        String correlationId) {

    /** Events from older senders carry no correlation id. */
    public DocumentReadyEvent(UUID documentId, String checksum, int chunkCount, Instant readyAt) {
        this(documentId, checksum, chunkCount, readyAt, null);
    }
}
