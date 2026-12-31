package com.suraj.rag.embedding.domain;

import java.util.List;
import java.util.UUID;

/**
 * Which chunks a search may return.
 *
 * @param documentIds only these documents; empty means every document the caller may see
 * @param ownerId only documents this person owns; null when the caller may see every document
 * @param embeddingModel only vectors made with this model, since vectors of other models are not
 *     comparable
 */
public record SearchFilter(List<UUID> documentIds, String ownerId, String embeddingModel) {

    public SearchFilter {
        documentIds = documentIds == null ? List.of() : List.copyOf(documentIds);
    }

    public static SearchFilter of(List<UUID> documentIds, String embeddingModel) {
        return new SearchFilter(documentIds, null, embeddingModel);
    }

    public boolean matches(EmbeddingVector vector) {
        return embeddingModel.equals(vector.embeddingModel())
                && (documentIds.isEmpty() || documentIds.contains(vector.documentId()))
                && (ownerId == null || ownerId.equals(vector.ownerId()));
    }
}
