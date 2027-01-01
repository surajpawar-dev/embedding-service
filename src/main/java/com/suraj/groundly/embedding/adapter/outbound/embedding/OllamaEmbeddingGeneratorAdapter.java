package com.suraj.groundly.embedding.adapter.outbound.embedding;

import com.suraj.groundly.embedding.config.EmbeddingProperties;
import com.suraj.groundly.embedding.config.OllamaProperties;
import com.suraj.groundly.embedding.config.ResilienceNames;
import com.suraj.groundly.embedding.exception.EmbeddingGenerationException;
import com.suraj.groundly.embedding.platform.aop.Monitored;
import com.suraj.groundly.embedding.port.outbound.EmbeddingGeneratorPort;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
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
@Monitored
@ConditionalOnProperty(prefix = "embedding", name = "provider", havingValue = "ollama")
public class OllamaEmbeddingGeneratorAdapter implements EmbeddingGeneratorPort {

    private final RestTemplate ollamaRestTemplate;
    private final OllamaProperties properties;
    private final EmbeddingProperties embeddingProperties;
    private final Retry retry;
    private final CircuitBreaker circuitBreaker;

    public OllamaEmbeddingGeneratorAdapter(
            RestTemplate ollamaRestTemplate,
            OllamaProperties properties,
            EmbeddingProperties embeddingProperties,
            RetryRegistry retryRegistry,
            CircuitBreakerRegistry circuitBreakerRegistry) {
        this.ollamaRestTemplate = ollamaRestTemplate;
        this.properties = properties;
        this.embeddingProperties = embeddingProperties;
        this.retry = retryRegistry.retry(ResilienceNames.EMBEDDING_PROVIDER);
        this.circuitBreaker =
                circuitBreakerRegistry.circuitBreaker(ResilienceNames.EMBEDDING_PROVIDER);
    }

    @Override
    public List<float[]> embed(List<String> inputs, String model) {
        String resolvedModel =
                model == null || model.isBlank() ? properties.embeddingModel() : model;
        int batchSize = Math.max(1, embeddingProperties.batchSize());
        List<float[]> vectors = new ArrayList<>(inputs.size());
        for (int start = 0; start < inputs.size(); start += batchSize) {
            List<String> batch = inputs.subList(start, Math.min(inputs.size(), start + batchSize));
            vectors.addAll(protectedCall(() -> embedBatch(batch, resolvedModel)));
        }
        return vectors;
    }

    /** Each batch is retried on its own and counts toward the provider's circuit breaker. */
    private List<float[]> protectedCall(Supplier<List<float[]>> call) {
        try {
            return Retry.decorateSupplier(
                            retry, CircuitBreaker.decorateSupplier(circuitBreaker, call))
                    .get();
        } catch (CallNotPermittedException exception) {
            throw new EmbeddingGenerationException(
                    "Embedding provider is unavailable, circuit breaker is open", exception);
        }
    }

    private List<float[]> embedBatch(List<String> batch, String model) {
        try {
            OllamaEmbedResponse response =
                    ollamaRestTemplate.postForObject(
                            properties.embedPath(),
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
