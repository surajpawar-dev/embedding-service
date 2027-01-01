package com.suraj.groundly.embedding.domain;

import java.util.UUID;

/**
 * A job about to start.
 *
 * @param documentChecksum checksum of the document version being embedded, or null when only some
 *     chunks are embedded
 */
public record NewJob(
        UUID documentId,
        int totalChunks,
        String model,
        int dimension,
        String documentChecksum,
        String correlationId) {}
