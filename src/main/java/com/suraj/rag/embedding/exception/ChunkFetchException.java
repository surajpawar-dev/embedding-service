package com.suraj.rag.embedding.exception;

import com.suraj.rag.embedding.platform.error.ApplicationException;

public class ChunkFetchException extends ApplicationException {

    public ChunkFetchException(String message) {
        super(ErrorCode.CHUNK_FETCH_FAILED, message);
    }

    public ChunkFetchException(String message, Throwable cause) {
        super(ErrorCode.CHUNK_FETCH_FAILED, message, cause);
    }
}
