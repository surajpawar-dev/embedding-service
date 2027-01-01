package com.suraj.groundly.embedding.exception;

import com.suraj.groundly.embedding.platform.error.ApplicationException;

public class NotFoundException extends ApplicationException {

    public NotFoundException(String message) {
        super(ErrorCode.RESOURCE_NOT_FOUND, message);
    }
}
