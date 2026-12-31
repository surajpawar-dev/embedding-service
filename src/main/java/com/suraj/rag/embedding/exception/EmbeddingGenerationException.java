package com.suraj.rag.embedding.exception;

import com.suraj.rag.embedding.domain.FailureStage;

public class EmbeddingGenerationException extends EmbeddingException {

    public EmbeddingGenerationException(String message) {
        super(ErrorCode.EMBEDDING_GENERATION_FAILED, message);
    }

    public EmbeddingGenerationException(String message, Throwable cause) {
        super(ErrorCode.EMBEDDING_GENERATION_FAILED, message, cause);
    }

    @Override
    public FailureStage stage() {
        return FailureStage.EMBEDDING;
    }
}
