package com.suraj.rag.embedding.exception;

/** A request or a provider result that fails validation. The code sets the status. */
public class InvalidEmbeddingRequestException extends EmbeddingException {

    public InvalidEmbeddingRequestException(ErrorCode errorCode, String message) {
        super(errorCode, message);
    }
}
