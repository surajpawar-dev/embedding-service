package com.suraj.groundly.embedding.config;

import com.suraj.groundly.embedding.platform.outbox.OutboxProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({
    EmbeddingProperties.class,
    DocumentServiceProperties.class,
    OllamaProperties.class,
    OpenSearchProperties.class,
    AwsSqsProperties.class,
    SecurityProperties.class,
    SearchProperties.class,
    OutboxProperties.class,
    QueryCacheProperties.class
})
public class PropertiesConfig {}
