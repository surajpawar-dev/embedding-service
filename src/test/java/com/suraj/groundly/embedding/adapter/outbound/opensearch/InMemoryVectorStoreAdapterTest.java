package com.suraj.groundly.embedding.adapter.outbound.opensearch;

import static com.suraj.groundly.embedding.adapter.outbound.opensearch.TestVectors.MODEL;
import static com.suraj.groundly.embedding.adapter.outbound.opensearch.TestVectors.vector;
import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.embedding.domain.EmbeddingVector;
import com.suraj.groundly.embedding.domain.SearchFilter;
import com.suraj.groundly.embedding.port.outbound.VectorStorePort.ScoredEmbeddingVector;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class InMemoryVectorStoreAdapterTest {

    private final InMemoryVectorStoreAdapter store = new InMemoryVectorStoreAdapter();
    private final UUID documentId = UUID.randomUUID();
    private final UUID otherDocumentId = UUID.randomUUID();
    private EmbeddingVector invoice;
    private EmbeddingVector policy;
    private EmbeddingVector other;

    @BeforeEach
    void setUp() {
        invoice = vector(documentId, "Invoice INV-2041 is due on 14 March", 0f, 1f);
        policy = vector(documentId, "Refunds are accepted within thirty days", 1f, 0f);
        other = vector(otherDocumentId, "Invoice INV-2041 copy for archive", 0f, 1f);
        store.upsertAll(List.of(invoice, policy, other));
    }

    @Test
    void keywordSearchMatchesExactTerms() {
        List<ScoredEmbeddingVector> hits =
                store.keywordSearch(
                        "when is INV-2041 due", 5, SearchFilter.of(List.of(documentId), MODEL));

        assertThat(hits)
                .extracting(hit -> hit.vector().chunkId())
                .containsExactly(invoice.chunkId());
    }

    @Test
    void hybridSearchFindsKeywordMatchThatVectorSearchRanksLow() {
        // The query vector points at the refund chunk, but the words point at the invoice chunk.
        List<ScoredEmbeddingVector> hits =
                store.hybridSearch(
                        "INV-2041 due date",
                        new float[] {1f, 0f},
                        2,
                        SearchFilter.of(List.of(documentId), MODEL));

        assertThat(hits)
                .extracting(hit -> hit.vector().chunkId())
                .containsExactly(invoice.chunkId(), policy.chunkId());
    }

    @Test
    void searchesRespectDocumentFilter() {
        assertThat(store.keywordSearch("archive", 5, SearchFilter.of(List.of(documentId), MODEL)))
                .isEmpty();
        assertThat(store.keywordSearch("archive", 5, SearchFilter.of(null, MODEL)))
                .extracting(hit -> hit.vector().chunkId())
                .containsExactly(other.chunkId());
    }

    @Test
    void searchesOnlyReturnTheOwnersDocuments() {
        EmbeddingVector mine = TestVectors.ownedVector(documentId, "user-1", "payroll", 1f, 1f);
        EmbeddingVector theirs =
                TestVectors.ownedVector(otherDocumentId, "user-2", "payroll", 1f, 1f);
        store.upsertAll(List.of(mine, theirs));
        SearchFilter onlyMine = new SearchFilter(List.of(), "user-1", MODEL);

        assertThat(store.keywordSearch("payroll", 5, onlyMine))
                .extracting(hit -> hit.vector().chunkId())
                .containsExactly(mine.chunkId());
        assertThat(store.search(new float[] {1f, 1f}, 5, onlyMine))
                .extracting(hit -> hit.vector().ownerId())
                .containsOnly("user-1");
    }

    @Test
    void documentsSharedWithTheCallerAreFoundAlongsideTheirOwn() {
        EmbeddingVector mine = TestVectors.ownedVector(documentId, "user-1", "payroll", 1f, 1f);
        EmbeddingVector shared =
                TestVectors.ownedVector(otherDocumentId, "user-2", "payroll", 1f, 1f);
        store.upsertAll(List.of(mine, shared));
        SearchFilter withShared =
                new SearchFilter(
                        List.of(documentId, otherDocumentId),
                        "user-1",
                        MODEL,
                        List.of(otherDocumentId));

        assertThat(store.keywordSearch("payroll", 5, withShared))
                .extracting(hit -> hit.vector().documentId())
                .containsExactlyInAnyOrder(documentId, otherDocumentId);
    }

    @Test
    void deletingADocumentKeepsTheOthers() {
        store.deleteByDocumentId(documentId);

        assertThat(store.findByChunkId(invoice.chunkId())).isEmpty();
        assertThat(store.findByChunkId(policy.chunkId())).isEmpty();
        assertThat(store.findByChunkId(other.chunkId())).isPresent();
    }
}
