package com.suraj.groundly.embedding.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SearchModeTest {

    @Test
    void parsesModeIgnoringCase() {
        assertThat(SearchMode.from("Hybrid", SearchMode.VECTOR)).isEqualTo(SearchMode.HYBRID);
        assertThat(SearchMode.from("vector", SearchMode.HYBRID)).isEqualTo(SearchMode.VECTOR);
    }

    @Test
    void usesFallbackWhenMissing() {
        assertThat(SearchMode.from(null, SearchMode.HYBRID)).isEqualTo(SearchMode.HYBRID);
        assertThat(SearchMode.from("  ", SearchMode.VECTOR)).isEqualTo(SearchMode.VECTOR);
    }
}
