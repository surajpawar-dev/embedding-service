package com.suraj.groundly.embedding.adapter.outbound.security;

import com.suraj.groundly.embedding.config.ServiceClientProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * Gets and caches a token for this service from groundly-auth-service (client credentials grant).
 * The token is renewed a minute before it expires.
 */
@Component
public class ServiceTokenProvider {

    private static final Duration RENEW_BEFORE_EXPIRY = Duration.ofSeconds(60);

    private final ServiceClientProperties properties;
    private final RestClient restClient;
    private final Clock clock;

    private String cachedToken;
    private Instant renewAt = Instant.EPOCH;

    @Autowired
    public ServiceTokenProvider(ServiceClientProperties properties) {
        this(properties, RestClient.builder().requestFactory(timeouts()), Clock.systemUTC());
    }

    ServiceTokenProvider(
            ServiceClientProperties properties, RestClient.Builder builder, Clock clock) {
        this.properties = properties;
        this.restClient = builder.build();
        this.clock = clock;
    }

    private static SimpleClientHttpRequestFactory timeouts() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        return factory;
    }

    /** Empty when no client secret is configured, so calls go out without a token. */
    public synchronized Optional<String> token() {
        if (!properties.configured()) {
            return Optional.empty();
        }
        if (cachedToken == null || !clock.instant().isBefore(renewAt)) {
            fetch();
        }
        return Optional.of(cachedToken);
    }

    private void fetch() {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        Map<?, ?> response =
                restClient
                        .post()
                        .uri(properties.tokenUri())
                        .headers(
                                headers ->
                                        headers.setBasicAuth(
                                                properties.clientId(), properties.clientSecret()))
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .body(form)
                        .retrieve()
                        .body(Map.class);
        if (response == null || !(response.get("access_token") instanceof String token)) {
            throw new IllegalStateException("The auth service returned no access token");
        }
        long expiresIn =
                response.get("expires_in") instanceof Number seconds ? seconds.longValue() : 300;
        cachedToken = token;
        renewAt =
                clock.instant()
                        .plusSeconds(Math.max(0, expiresIn - RENEW_BEFORE_EXPIRY.toSeconds()));
    }
}
