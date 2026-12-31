package com.suraj.rag.embedding.exception;

import com.suraj.rag.embedding.platform.error.ApplicationException;

public class EmbeddingGenerationException extends ApplicationException {

    public EmbeddingGenerationException(String message) {
        super(ErrorCode.EMBEDDING_GENERATION_FAILED, message);
    }

    public EmbeddingGenerationException(String message, Throwable cause) {
        super(ErrorCode.EMBEDDING_GENERATION_FAILED, message, cause);
    }
}
