package com.suraj.rag.embedding.exception;

import com.suraj.rag.embedding.domain.FailureStage;

public class VectorStoreException extends EmbeddingException {

    public VectorStoreException(String message) {
        super(ErrorCode.VECTOR_STORE_FAILED, message);
    }

    public VectorStoreException(String message, Throwable cause) {
        super(ErrorCode.VECTOR_STORE_FAILED, message, cause);
    }

    @Override
    public FailureStage stage() {
        return FailureStage.OPENSEARCH;
    }
}
