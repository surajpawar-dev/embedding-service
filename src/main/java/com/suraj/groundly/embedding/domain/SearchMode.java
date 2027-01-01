package com.suraj.groundly.embedding.domain;

import java.util.Locale;

/** How chunks are retrieved for a question. */
public enum SearchMode {
    /** Nearest neighbours of the question's embedding only. */
    VECTOR,
    /** Keyword (BM25) and vector results merged into one ranking. */
    HYBRID;

    public static SearchMode from(String value, SearchMode fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return SearchMode.valueOf(value.trim().toUpperCase(Locale.ROOT));
    }
}
