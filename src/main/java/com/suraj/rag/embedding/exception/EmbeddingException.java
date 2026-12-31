package com.suraj.rag.embedding.exception;

import com.suraj.rag.embedding.domain.FailureStage;
import com.suraj.rag.embedding.platform.error.ApplicationException;

/** Base class for the embedding service's own errors. */
public class EmbeddingException extends ApplicationException {

    public EmbeddingException(ErrorCode errorCode, String message) {
        super(errorCode, message);
    }

    public EmbeddingException(ErrorCode errorCode, String message, Throwable cause) {
        super(errorCode, message, cause);
    }

    /** The stage of the pipeline this error belongs to, used in failure logs. */
    public FailureStage stage() {
        return FailureStage.UNKNOWN;
    }
}
