package com.suraj.rag.embedding.domain;

import java.util.UUID;

/** A failed embedding job, written to the failure table. */
public record FailureEntry(
        UUID jobId,
        UUID documentId,
        FailureStage stage,
        String errorCode,
        String errorMessage,
        boolean permanent) {}
