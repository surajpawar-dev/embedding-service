package com.suraj.rag.embedding.exception;

import com.suraj.rag.embedding.domain.FailureStage;

public class ChunkFetchException extends EmbeddingException {

    public ChunkFetchException(String message) {
        super(ErrorCode.CHUNK_FETCH_FAILED, message);
    }

    public ChunkFetchException(String message, Throwable cause) {
        super(ErrorCode.CHUNK_FETCH_FAILED, message, cause);
    }

    @Override
    public FailureStage stage() {
        return FailureStage.FETCH_CHUNK;
    }
}
