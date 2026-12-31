package com.suraj.rag.embedding.exception;

import com.suraj.rag.embedding.platform.error.ApplicationException;

public class EventPublishException extends ApplicationException {

    public EventPublishException(String message) {
        super(ErrorCode.EVENT_PUBLISH_FAILED, message);
    }

    public EventPublishException(String message, Throwable cause) {
        super(ErrorCode.EVENT_PUBLISH_FAILED, message, cause);
    }
}
