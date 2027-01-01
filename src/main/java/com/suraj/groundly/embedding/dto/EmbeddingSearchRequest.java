package com.suraj.groundly.embedding.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.UUID;

/**
 * @param query text that is embedded for the vector search
 * @param topK number of chunks to return
 * @param documentIds limits the search to these documents when not empty
 * @param mode {@code vector} or {@code hybrid}; the service default when empty
 * @param keywordQuery text for the keyword side of a hybrid search; {@code query} when empty
 */
public record EmbeddingSearchRequest(
        @NotBlank String query,
        @Min(1) @Max(100) Integer topK,
        List<UUID> documentIds,
        @Pattern(regexp = "(?i)vector|hybrid", message = "mode must be vector or hybrid")
                String mode,
        String keywordQuery) {

    public EmbeddingSearchRequest(String query, Integer topK, List<UUID> documentIds) {
        this(query, topK, documentIds, null, null);
    }
}
