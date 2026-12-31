package com.suraj.rag.embedding.adapter.outbound.embedding;

import com.suraj.rag.embedding.config.EmbeddingProperties;
import com.suraj.rag.embedding.config.OllamaProperties;
import com.suraj.rag.embedding.exception.EmbeddingGenerationException;
import com.suraj.rag.embedding.port.outbound.EmbeddingGeneratorPort;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

/**
 * Generates embeddings with Ollama's batch endpoint ({@code POST /api/embed}).
 *
 * <p>Inputs are sent in batches of {@code embedding.batch-size}. Each batch is retried on its own,
 * so one slow or failed call does not repeat work that already succeeded.
 */
@Component
@ConditionalOnProperty(prefix = "embedding", name = "provider", havingValue = "ollama")
public class OllamaEmbeddingGeneratorAdapter implements EmbeddingGeneratorPort {

    private static final String EMBED_PATH = "/api/embed";

    private final RestTemplate ollamaRestTemplate;
    private final OllamaProperties properties;
    private final EmbeddingProperties embeddingProperties;
    private final RetryTemplate retryTemplate;

    public OllamaEmbeddingGeneratorAdapter(
            RestTemplate ollamaRestTemplate,
            OllamaProperties properties,
            EmbeddingProperties embeddingProperties) {
        this.ollamaRestTemplate = ollamaRestTemplate;
        this.properties = properties;
        this.embeddingProperties = embeddingProperties;
        this.retryTemplate =
                RetryTemplate.builder()
                        .maxAttempts(3)
                        .exponentialBackoff(1000, 2.0, 10000)
                        .retryOn(EmbeddingGenerationException.class)
                        .build();
    }

    @Override
    public List<float[]> embed(List<String> inputs, String model) {
        String resolvedModel =
                model == null || model.isBlank() ? properties.embeddingModel() : model;
        int batchSize = Math.max(1, embeddingProperties.batchSize());
        List<float[]> vectors = new ArrayList<>(inputs.size());
        for (int start = 0; start < inputs.size(); start += batchSize) {
            List<String> batch = inputs.subList(start, Math.min(inputs.size(), start + batchSize));
            vectors.addAll(retryTemplate.execute(context -> embedBatch(batch, resolvedModel)));
        }
        return vectors;
    }

    private List<float[]> embedBatch(List<String> batch, String model) {
        try {
            OllamaEmbedResponse response =
                    ollamaRestTemplate.postForObject(
                            EMBED_PATH,
                            new OllamaEmbedRequest(model, batch, true),
                            OllamaEmbedResponse.class);
            if (response == null
                    || response.embeddings() == null
                    || response.embeddings().size() != batch.size()) {
                throw new EmbeddingGenerationException(
                        "Embedding provider returned a different number of vectors than inputs");
            }
            List<float[]> vectors = new ArrayList<>(batch.size());
            for (List<Double> values : response.embeddings()) {
                if (values == null || values.isEmpty()) {
                    throw new EmbeddingGenerationException(
                            "Embedding provider returned an empty vector");
                }
                float[] vector = new float[values.size()];
                for (int i = 0; i < values.size(); i++) {
                    vector[i] = values.get(i).floatValue();
                }
                vectors.add(vector);
            }
            return vectors;
        } catch (RestClientException exception) {
            throw new EmbeddingGenerationException("Embedding provider request failed", exception);
        }
    }

    private record OllamaEmbedRequest(String model, List<String> input, boolean truncate) {}

    private record OllamaEmbedResponse(List<List<Double>> embeddings) {}
}
