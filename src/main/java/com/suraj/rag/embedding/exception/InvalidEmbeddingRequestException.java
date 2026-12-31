package com.suraj.rag.embedding.exception;

import com.suraj.rag.embedding.platform.error.ApplicationException;

/** A request or a provider result that fails validation. The code sets the status. */
public class InvalidEmbeddingRequestException extends ApplicationException {

    public InvalidEmbeddingRequestException(ErrorCode errorCode, String message) {
        super(errorCode, message);
    }
}
