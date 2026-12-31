package com.suraj.rag.embedding.exception;

public class NotFoundException extends EmbeddingException {

    public NotFoundException(String message) {
        super(ErrorCode.RESOURCE_NOT_FOUND, message);
    }
}
