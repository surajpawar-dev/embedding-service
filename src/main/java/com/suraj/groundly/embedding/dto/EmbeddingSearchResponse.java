package com.suraj.groundly.embedding.dto;

import java.util.List;

/**
 * @param matches best chunks first
 * @param mode the search mode that produced them ({@code VECTOR} or {@code HYBRID})
 */
public record EmbeddingSearchResponse(List<EmbeddingSearchMatch> matches, String mode) {}
