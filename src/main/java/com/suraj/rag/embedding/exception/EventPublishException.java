package com.suraj.rag.embedding.exception;

import com.suraj.rag.embedding.domain.FailureStage;

public class EventPublishException extends EmbeddingException {

    public EventPublishException(String message) {
        super(ErrorCode.EVENT_PUBLISH_FAILED, message);
    }

    public EventPublishException(String message, Throwable cause) {
        super(ErrorCode.EVENT_PUBLISH_FAILED, message, cause);
    }

    @Override
    public FailureStage stage() {
        return FailureStage.PUBLISH_EVENT;
    }
}
