package com.suraj.rag.embedding.exception;

import com.suraj.rag.embedding.platform.error.ApplicationException;

public class NotFoundException extends ApplicationException {

    public NotFoundException(String message) {
        super(ErrorCode.RESOURCE_NOT_FOUND, message);
    }
}
