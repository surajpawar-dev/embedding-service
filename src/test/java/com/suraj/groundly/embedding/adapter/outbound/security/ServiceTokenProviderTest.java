package com.suraj.groundly.embedding.adapter.outbound.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.suraj.groundly.embedding.config.ServiceClientProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class ServiceTokenProviderTest {

    private static final String TOKEN_URI = "http://auth.test/oauth2/token";

    @Test
    void noSecretMeansNoToken() {
        ServiceClientProperties properties =
                new ServiceClientProperties(TOKEN_URI, "embedding-service", "");
        assertThat(new ServiceTokenProvider(properties).token()).isEmpty();
    }

    @Test
    void cachesTheTokenUntilShortlyBeforeItExpires() {
        ServiceClientProperties properties =
                new ServiceClientProperties(TOKEN_URI, "embedding-service", "secret");
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(ExpectedCount.times(2), requestTo(TOKEN_URI))
                .andExpect(header("Authorization", "Basic ZW1iZWRkaW5nLXNlcnZpY2U6c2VjcmV0"))
                .andExpect(content().string("grant_type=client_credentials"))
                .andRespond(
                        withSuccess(
                                "{\"access_token\":\"abc\",\"expires_in\":900}",
                                MediaType.APPLICATION_JSON));
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-01-01T00:00:00Z"));
        Clock clock =
                new Clock() {
                    @Override
                    public ZoneOffset getZone() {
                        return ZoneOffset.UTC;
                    }

                    @Override
                    public Clock withZone(java.time.ZoneId zone) {
                        return this;
                    }

                    @Override
                    public Instant instant() {
                        return now.get();
                    }
                };
        ServiceTokenProvider provider = new ServiceTokenProvider(properties, builder, clock);

        assertThat(provider.token()).contains("abc");
        now.set(now.get().plus(Duration.ofMinutes(10)));
        assertThat(provider.token()).contains("abc");
        now.set(now.get().plus(Duration.ofMinutes(4)).plusSeconds(1));
        assertThat(provider.token()).contains("abc");
        server.verify();
    }
}
