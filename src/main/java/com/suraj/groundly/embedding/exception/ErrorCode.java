package com.suraj.groundly.embedding.exception;

import com.suraj.groundly.embedding.domain.FailureStage;
import com.suraj.groundly.embedding.platform.error.ApiErrorCode;
import org.springframework.http.HttpStatus;

/** Errors the embedding service returns. The HTTP status of each error lives here only. */
public enum ErrorCode implements ApiErrorCode {
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "The resource was not found", FailureStage.UNKNOWN),
    DUPLICATE_CHUNK_IDS(
            HttpStatus.BAD_REQUEST, "The request repeats a chunk id", FailureStage.UNKNOWN),
    CHUNKS_NOT_FOUND(
            HttpStatus.NOT_FOUND, "Some requested chunks do not exist", FailureStage.FETCH_CHUNK),
    CHUNK_CONTENT_EMPTY(
            HttpStatus.UNPROCESSABLE_ENTITY, "A chunk has no text to embed", FailureStage.CHECKSUM),
    CHECKSUM_VALIDATION_FAILED(
            HttpStatus.UNPROCESSABLE_ENTITY, "A chunk has no checksum", FailureStage.CHECKSUM),
    CHUNK_FETCH_FAILED(
            HttpStatus.BAD_GATEWAY,
            "The document service could not return chunks",
            FailureStage.FETCH_CHUNK),
    EMBEDDING_GENERATION_FAILED(
            HttpStatus.BAD_GATEWAY, "The embedding model failed", FailureStage.EMBEDDING),
    EMBEDDING_DIMENSION_MISMATCH(
            HttpStatus.BAD_GATEWAY,
            "The embedding model returned the wrong vector size",
            FailureStage.EMBEDDING),
    VECTOR_STORE_FAILED(HttpStatus.BAD_GATEWAY, "The vector store failed", FailureStage.OPENSEARCH),
    EVENT_PUBLISH_FAILED(
            HttpStatus.INTERNAL_SERVER_ERROR,
            "The event could not be published",
            FailureStage.PUBLISH_EVENT);

    private final HttpStatus status;
    private final String title;
    private final FailureStage stage;

    ErrorCode(HttpStatus status, String title, FailureStage stage) {
        this.status = status;
        this.title = title;
        this.stage = stage;
    }

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String title() {
        return title;
    }

    /** The pipeline stage a failure with this code belongs to, recorded in failure logs. */
    public FailureStage stage() {
        return stage;
    }
}
