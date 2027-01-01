package com.suraj.groundly.embedding.config;

import com.suraj.groundly.embedding.adapter.outbound.security.ServiceTokenProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;

@Configuration
@EnableConfigurationProperties(ServiceClientProperties.class)
public class HttpClientConfig {

    /** Sends this service's own token, so the processing service accepts the call with login on. */
    @Bean
    RestTemplate documentServiceRestTemplate(
            RestTemplateBuilder builder,
            DocumentServiceProperties properties,
            ServiceTokenProvider serviceTokenProvider) {
        return builder.rootUri(properties.baseUrl())
                .connectTimeout(properties.requestTimeout())
                .readTimeout(properties.requestTimeout())
                .additionalInterceptors(
                        (request, body, execution) -> {
                            serviceTokenProvider
                                    .token()
                                    .ifPresent(token -> request.getHeaders().setBearerAuth(token));
                            return execution.execute(request, body);
                        })
                .build();
    }

    /**
     * Calls the processing service with no token of its own: the caller adds the person's token, so
     * the processing service answers for that person.
     */
    @Bean
    RestTemplate documentAccessRestTemplate(
            RestTemplateBuilder builder, DocumentServiceProperties properties) {
        return builder.rootUri(properties.baseUrl())
                .connectTimeout(properties.requestTimeout())
                .readTimeout(properties.requestTimeout())
                .build();
    }

    @Bean
    RestTemplate ollamaRestTemplate(RestTemplateBuilder builder, OllamaProperties properties) {
        return builder.rootUri(properties.baseUrl())
                .connectTimeout(properties.requestTimeout())
                .readTimeout(properties.requestTimeout())
                .build();
    }
}
