package com.suraj.groundly.embedding.adapter.outbound.embedding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.suraj.groundly.embedding.config.EmbeddingProperties;
import com.suraj.groundly.embedding.config.OllamaProperties;
import com.suraj.groundly.embedding.config.ResilienceNames;
import com.suraj.groundly.embedding.exception.EmbeddingGenerationException;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.DefaultUriBuilderFactory;

class OllamaEmbeddingGeneratorAdapterTest {

    private static final String BASE = "http://ollama.test";

    private RestTemplate restTemplate;
    private MockRestServiceServer server;
    private CircuitBreakerRegistry breakers;

    @BeforeEach
    void setUp() {
        restTemplate = new RestTemplate();
        restTemplate.setUriTemplateHandler(new DefaultUriBuilderFactory(BASE));
        server = MockRestServiceServer.bindTo(restTemplate).build();
        breakers =
                CircuitBreakerRegistry.of(
                        CircuitBreakerConfig.custom()
                                .minimumNumberOfCalls(2)
                                .slidingWindowSize(2)
                                .failureRateThreshold(50)
                                .build());
    }

    private OllamaEmbeddingGeneratorAdapter adapter(int batchSize) {
        RetryRegistry retries =
                RetryRegistry.of(
                        RetryConfig.custom()
                                .maxAttempts(2)
                                .waitDuration(Duration.ofMillis(1))
                                .retryExceptions(EmbeddingGenerationException.class)
                                .build());
        return new OllamaEmbeddingGeneratorAdapter(
                restTemplate,
                new OllamaProperties(BASE, "nomic-embed-text", Duration.ofSeconds(5), "/api/embed"),
                new EmbeddingProperties("ollama", "nomic-embed-text", 2, batchSize, 1, 1, null),
                retries,
                breakers);
    }

    @Test
    void embedsInBatchesWithTheDefaultModel() {
        server.expect(times(2), requestTo(BASE + "/api/embed"))
                .andExpect(
                        content().string(org.hamcrest.Matchers.containsString("nomic-embed-text")))
                .andRespond(
                        withSuccess("{\"embeddings\":[[0.1,0.2]]}", MediaType.APPLICATION_JSON));

        List<float[]> vectors = adapter(1).embed(List.of("a", "b"), " ");

        assertThat(vectors).hasSize(2);
        assertThat(vectors.getFirst()).containsExactly(0.1f, 0.2f);
        server.verify();
    }

    @Test
    void retriesAServerErrorOnce() {
        server.expect(requestTo(BASE + "/api/embed")).andRespond(withServerError());
        server.expect(requestTo(BASE + "/api/embed"))
                .andRespond(withSuccess("{\"embeddings\":[[1,2]]}", MediaType.APPLICATION_JSON));

        assertThat(adapter(4).embed(List.of("a"), "custom-model")).hasSize(1);
        server.verify();
    }

    @Test
    void wrongVectorCountOrEmptyVectorFails() {
        server.expect(times(2), requestTo(BASE + "/api/embed"))
                .andRespond(withSuccess("{\"embeddings\":[]}", MediaType.APPLICATION_JSON));
        OllamaEmbeddingGeneratorAdapter first = adapter(4);
        List<String> input = List.of("a");
        assertThatThrownBy(() -> first.embed(input, null))
                .isInstanceOf(EmbeddingGenerationException.class);

        server.reset();
        server.expect(times(2), requestTo(BASE + "/api/embed"))
                .andRespond(withSuccess("{\"embeddings\":[[]]}", MediaType.APPLICATION_JSON));
        OllamaEmbeddingGeneratorAdapter second = adapter(4);
        assertThatThrownBy(() -> second.embed(input, null))
                .isInstanceOf(EmbeddingGenerationException.class);
    }

    @Test
    void openCircuitFailsFastAsUnavailable() {
        breakers.circuitBreaker(ResilienceNames.EMBEDDING_PROVIDER).transitionToOpenState();

        OllamaEmbeddingGeneratorAdapter adapter = adapter(4);
        List<String> input = List.of("a");
        assertThatThrownBy(() -> adapter.embed(input, null))
                .isInstanceOf(EmbeddingGenerationException.class)
                .hasMessageContaining("circuit breaker is open");
    }
}
