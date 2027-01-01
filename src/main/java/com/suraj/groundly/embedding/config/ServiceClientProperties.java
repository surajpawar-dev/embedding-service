package com.suraj.groundly.embedding.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * This service's own account on groundly-auth-service. It gets a token with it to read chunks from
 * the processing service, because those calls start from an SQS message and carry no person's
 * token.
 *
 * @param tokenUri the auth service's {@code /oauth2/token}
 * @param clientId client id
 * @param clientSecret client secret; when empty, calls go out without a token
 */
@ConfigurationProperties(prefix = "security.service-client")
public record ServiceClientProperties(
        @DefaultValue("http://localhost:8084/oauth2/token") String tokenUri,
        @DefaultValue("embedding-service") String clientId,
        String clientSecret) {

    public boolean configured() {
        return clientSecret != null && !clientSecret.isBlank();
    }
}
