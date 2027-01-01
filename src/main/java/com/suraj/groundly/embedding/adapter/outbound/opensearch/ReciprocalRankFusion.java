package com.suraj.groundly.embedding.adapter.outbound.opensearch;

import com.suraj.groundly.embedding.port.outbound.VectorStorePort.ScoredEmbeddingVector;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Merges ranked result lists with reciprocal rank fusion: each chunk scores the sum of 1 / (k +
 * rank) over the lists it appears in. Ranks are used instead of raw scores, so BM25 and cosine
 * scores, which are on different scales, can be combined without tuning.
 */
public final class ReciprocalRankFusion {

    private ReciprocalRankFusion() {}

    public static List<ScoredEmbeddingVector> fuse(
            List<List<ScoredEmbeddingVector>> rankings, int rankConstant, int topK) {
        Map<UUID, ScoredEmbeddingVector> vectors = new LinkedHashMap<>();
        Map<UUID, Double> scores = new LinkedHashMap<>();
        for (List<ScoredEmbeddingVector> ranking : rankings) {
            for (int i = 0; i < ranking.size(); i++) {
                ScoredEmbeddingVector hit = ranking.get(i);
                UUID chunkId = hit.vector().chunkId();
                vectors.putIfAbsent(chunkId, hit);
                scores.merge(chunkId, 1.0 / (rankConstant + i + 1), Double::sum);
            }
        }
        return scores.entrySet().stream()
                .sorted(Map.Entry.<UUID, Double>comparingByValue(Comparator.reverseOrder()))
                .limit(topK)
                .map(
                        entry ->
                                new ScoredEmbeddingVector(
                                        vectors.get(entry.getKey()).vector(), entry.getValue()))
                .toList();
    }
}
