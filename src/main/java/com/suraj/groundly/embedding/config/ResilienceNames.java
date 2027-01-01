package com.suraj.groundly.embedding.config;

/**
 * Names of the Resilience4j instances configured under {@code resilience4j.*} in application.yml.
 */
public final class ResilienceNames {

    public static final String EMBEDDING_PROVIDER = "embeddingProvider";
    public static final String OPEN_SEARCH = "openSearch";
    public static final String PROCESSING_SERVICE = "processingService";
    public static final String SQS = "sqs";

    private ResilienceNames() {}
}
