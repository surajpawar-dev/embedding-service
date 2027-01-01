package com.suraj.groundly.embedding.domain;

public enum FailureStage {
    FETCH_CHUNK,
    CHECKSUM,
    EMBEDDING,
    OPENSEARCH,
    POSTGRES,
    PUBLISH_EVENT,
    UNKNOWN
}
