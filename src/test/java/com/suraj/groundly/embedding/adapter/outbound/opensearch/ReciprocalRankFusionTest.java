package com.suraj.groundly.embedding.adapter.outbound.opensearch;

import static com.suraj.groundly.embedding.adapter.outbound.opensearch.TestVectors.scored;
import static com.suraj.groundly.embedding.adapter.outbound.opensearch.TestVectors.vector;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.suraj.groundly.embedding.domain.EmbeddingVector;
import com.suraj.groundly.embedding.port.outbound.VectorStorePort.ScoredEmbeddingVector;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReciprocalRankFusionTest {

    private final UUID documentId = UUID.randomUUID();
    private final EmbeddingVector a = vector(documentId, "a", 1f);
    private final EmbeddingVector b = vector(documentId, "b", 1f);
    private final EmbeddingVector c = vector(documentId, "c", 1f);

    @Test
    void chunkFoundByBothSearchesRanksFirst() {
        List<ScoredEmbeddingVector> keyword = List.of(scored(a, 12.0), scored(b, 8.0));
        List<ScoredEmbeddingVector> semantic = List.of(scored(c, 0.9), scored(b, 0.8));

        List<ScoredEmbeddingVector> fused =
                ReciprocalRankFusion.fuse(List.of(keyword, semantic), 60, 10);

        assertThat(fused)
                .extracting(hit -> hit.vector().chunkId())
                .containsExactly(b.chunkId(), a.chunkId(), c.chunkId());
        assertThat(fused.get(0).score()).isCloseTo(2.0 / 62, within(1e-9));
    }

    @Test
    void keepsOnlyTopK() {
        List<ScoredEmbeddingVector> fused =
                ReciprocalRankFusion.fuse(
                        List.of(List.of(scored(a, 3), scored(b, 2), scored(c, 1))), 60, 2);

        assertThat(fused)
                .extracting(hit -> hit.vector().chunkId())
                .containsExactly(a.chunkId(), b.chunkId());
    }

    @Test
    void emptyInputGivesEmptyResult() {
        assertThat(ReciprocalRankFusion.fuse(List.of(List.of(), List.of()), 60, 5)).isEmpty();
    }
}
