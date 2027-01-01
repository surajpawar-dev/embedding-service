package com.suraj.groundly.embedding.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "opensearch")
public record OpenSearchProperties(
        @NotBlank String endpoint,
        @NotBlank String username,
        @NotBlank String password,
        @NotBlank String readAlias,
        @NotBlank String writeAlias,
        @Valid Bulk bulk,
        @Valid Bootstrap bootstrap,
        Timeouts timeouts) {

    public OpenSearchProperties {
        timeouts = timeouts == null ? new Timeouts(null, null) : timeouts;
    }

    /**
     * @param connect time allowed to open a connection
     * @param socket time allowed to wait for a response
     */
    public record Timeouts(Duration connect, Duration socket) {
        public Timeouts {
            connect = connect == null ? Duration.ofSeconds(5) : connect;
            socket = socket == null ? Duration.ofSeconds(30) : socket;
        }
    }

    public record Bulk(@Min(1) int batchSize, @Min(1) int maxPayloadMb) {}

    /**
     * @param shards primary shards for a newly created index
     * @param replicas replica shards for a newly created index (use 0 on a single-node cluster)
     * @param refreshInterval refresh interval for a newly created index, for example {@code 1s}
     */
    public record Bootstrap(
            boolean enabled,
            @NotBlank String indexName,
            @Min(1) Integer shards,
            @Min(0) Integer replicas,
            String refreshInterval) {}
}
