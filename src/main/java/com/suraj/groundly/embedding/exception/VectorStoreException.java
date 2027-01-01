package com.suraj.groundly.embedding.exception;

import com.suraj.groundly.embedding.platform.error.ApplicationException;

public class VectorStoreException extends ApplicationException {

    public VectorStoreException(String message) {
        super(ErrorCode.VECTOR_STORE_FAILED, message);
    }

    public VectorStoreException(String message, Throwable cause) {
        super(ErrorCode.VECTOR_STORE_FAILED, message, cause);
    }
}
