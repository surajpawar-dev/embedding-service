package com.suraj.rag.embedding.adapter.outbound.cache;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EmbeddingCodecTest {

    @Test
    void anEmbeddingSurvivesTheRoundTrip() {
        float[] embedding = {0.25f, -1.5f, 3.75f};

        assertThat(EmbeddingCodec.decode(EmbeddingCodec.encode(embedding)))
                .containsExactly(embedding);
    }

    @Test
    void theKeyHidesTheQuestionAndIgnoresOuterSpaces() {
        String key = EmbeddingCodec.key("rag:q:", "nomic", "  salary slip  ");

        assertThat(key)
                .startsWith("rag:q:nomic:")
                .doesNotContain("salary")
                .isEqualTo(EmbeddingCodec.key("rag:q:", "nomic", "salary slip"));
    }

    @Test
    void eachModelHasItsOwnKey() {
        assertThat(EmbeddingCodec.key("p:", "a", "q"))
                .isNotEqualTo(EmbeddingCodec.key("p:", "b", "q"));
    }
}
