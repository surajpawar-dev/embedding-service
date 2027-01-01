package com.suraj.groundly.embedding.config;

import com.suraj.groundly.embedding.domain.SearchMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Retrieval settings.
 *
 * @param mode default search mode when a request does not name one
 * @param hybrid how keyword and vector results are merged in {@link SearchMode#HYBRID}
 */
@Validated
@ConfigurationProperties(prefix = "search")
public record SearchProperties(@NotNull SearchMode mode, @Valid Hybrid hybrid) {

    /**
     * @param technique {@code RRF} (OpenSearch 2.19+ score-ranker pipeline), {@code NORMALIZATION}
     *     (OpenSearch 2.10+ normalization pipeline) or {@code CLIENT} (two searches merged with
     *     reciprocal rank fusion in this service; works on any OpenSearch version)
     * @param pipelineName name of the search pipeline this service creates on startup
     * @param rankConstant the {@code k} in 1 / (k + rank) for reciprocal rank fusion
     * @param keywordWeight share of the keyword score for {@code NORMALIZATION}; the vector score
     *     gets the rest
     * @param candidates hits taken from each of the keyword and vector searches before merging;
     *     vector-only search gathers as many before keeping the best
     */
    public record Hybrid(
            @NotNull Technique technique,
            @NotBlank String pipelineName,
            @Min(1) int rankConstant,
            @DecimalMin("0.0") @DecimalMax("1.0") double keywordWeight,
            @Min(1) @Max(200) int candidates) {}

    public enum Technique {
        RRF,
        NORMALIZATION,
        CLIENT
    }
}
