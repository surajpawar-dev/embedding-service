package com.suraj.groundly.embedding.dto;

import com.suraj.groundly.embedding.domain.EmbeddingStatus;
import java.util.UUID;

public record StatusResponse(
        UUID documentId,
        long totalChunks,
        long completedChunks,
        long failedChunks,
        EmbeddingStatus status) {}
