package com.suraj.groundly.embedding.domain;

import org.springframework.stereotype.Component;

@Component
public class EmbeddingStatusPolicy {

    public EmbeddingStatus aggregate(long total, long completed, long failed) {
        if (total == 0) {
            return EmbeddingStatus.PENDING;
        }
        if (failed > 0 && completed > 0) {
            return EmbeddingStatus.PARTIAL_FAILED;
        }
        if (failed > 0) {
            return EmbeddingStatus.FAILED;
        }
        if (completed == total) {
            return EmbeddingStatus.READY;
        }
        return EmbeddingStatus.PROCESSING;
    }

    /**
     * Status of a document whose latest job has no chunk rows: a job that failed before any chunk
     * was stored is FAILED, a finished one is READY, one still running is PROCESSING.
     */
    public EmbeddingStatus ofJobWithoutChunks(EmbeddingStatus jobStatus) {
        return switch (jobStatus) {
            case FAILED, READY -> jobStatus;
            default -> EmbeddingStatus.PROCESSING;
        };
    }
}
