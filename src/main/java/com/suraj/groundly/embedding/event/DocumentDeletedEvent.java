package com.suraj.groundly.embedding.event;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;

/** Sent by the processing service when a document is deleted. */
public record DocumentDeletedEvent(
        @NotNull UUID documentId, String ownerId, Instant deletedAt, String correlationId) {}
