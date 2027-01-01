package com.suraj.groundly.embedding.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EmbeddingVectorTest {

    private static final UUID ID = UUID.randomUUID();
    private static final Instant AT = Instant.EPOCH;

    private static EmbeddingVector vector(float[] values, String content) {
        return new EmbeddingVector(
                ID,
                ID,
                ID,
                1,
                content,
                values,
                "m",
                values.length,
                1,
                "s",
                "t",
                "en",
                "src",
                null,
                Map.of(),
                "dc",
                "c",
                null,
                AT);
    }

    @Test
    void equalityComparesVectorValues() {
        EmbeddingVector a = vector(new float[] {1f, 2f}, "text");
        EmbeddingVector b = vector(new float[] {1f, 2f}, "text");
        EmbeddingVector c = vector(new float[] {1f, 3f}, "text");

        // Equality follows the ids, the model, the content checksum and the values.
        assertThat(a)
                .isEqualTo(a)
                .isEqualTo(b)
                .hasSameHashCodeAs(b)
                .isNotEqualTo(c)
                .isNotEqualTo(null)
                .isNotEqualTo("text")
                .isEqualTo(vector(new float[] {1f, 2f}, "same checksum, other text"));
    }

    @Test
    void toStringLeavesOutContentAndValues() {
        String text = vector(new float[] {0.123f}, "secret contract text").toString();

        assertThat(text)
                .doesNotContain("secret contract text")
                .doesNotContain("0.123")
                .contains(ID.toString());
    }
}
