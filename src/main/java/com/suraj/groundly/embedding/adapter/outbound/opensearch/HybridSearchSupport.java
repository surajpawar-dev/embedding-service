package com.suraj.groundly.embedding.adapter.outbound.opensearch;

import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.stereotype.Component;

/** Remembers whether the OpenSearch search pipeline for hybrid search can be used. */
@Component
public class HybridSearchSupport {

    private final AtomicBoolean pipelineAvailable = new AtomicBoolean(false);

    public boolean pipelineAvailable() {
        return pipelineAvailable.get();
    }

    public void enablePipeline() {
        pipelineAvailable.set(true);
    }

    public void disablePipeline() {
        pipelineAvailable.set(false);
    }
}
