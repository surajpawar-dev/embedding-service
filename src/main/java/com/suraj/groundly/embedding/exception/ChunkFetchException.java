package com.suraj.groundly.embedding.exception;

import com.suraj.groundly.embedding.platform.error.ApplicationException;

public class ChunkFetchException extends ApplicationException {

    public ChunkFetchException(String message) {
        super(ErrorCode.CHUNK_FETCH_FAILED, message);
    }

    public ChunkFetchException(String message, Throwable cause) {
        super(ErrorCode.CHUNK_FETCH_FAILED, message, cause);
    }
}
