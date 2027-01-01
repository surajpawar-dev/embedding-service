package com.suraj.groundly.embedding.exception;

import com.suraj.groundly.embedding.platform.error.ApplicationException;

public class EventPublishException extends ApplicationException {

    public EventPublishException(String message) {
        super(ErrorCode.EVENT_PUBLISH_FAILED, message);
    }

    public EventPublishException(String message, Throwable cause) {
        super(ErrorCode.EVENT_PUBLISH_FAILED, message, cause);
    }
}
