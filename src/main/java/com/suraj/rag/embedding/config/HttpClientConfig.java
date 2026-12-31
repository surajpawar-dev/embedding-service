package com.suraj.rag.embedding.config;

import com.suraj.rag.embedding.adapter.outbound.security.ServiceTokenProvider;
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
                .setConnectTimeout(properties.requestTimeout())
                .setReadTimeout(properties.requestTimeout())
                .additionalInterceptors(
                        (request, body, execution) -> {
                            serviceTokenProvider
                                    .token()
                                    .ifPresent(token -> request.getHeaders().setBearerAuth(token));
                            return execution.execute(request, body);
                        })
                .build();
    }

    @Bean
    RestTemplate ollamaRestTemplate(RestTemplateBuilder builder, OllamaProperties properties) {
        return builder.rootUri(properties.baseUrl())
                .setConnectTimeout(properties.requestTimeout())
                .setReadTimeout(properties.requestTimeout())
                .build();
    }
}
