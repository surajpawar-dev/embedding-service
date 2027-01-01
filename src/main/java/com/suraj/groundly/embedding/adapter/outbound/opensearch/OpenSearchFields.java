package com.suraj.groundly.embedding.adapter.outbound.opensearch;

/** Field names of the vector index and keys of the OpenSearch query language. */
final class OpenSearchFields {

    static final String BOOL = "bool";
    static final String SHOULD = "should";
    static final String MINIMUM_SHOULD_MATCH = "minimum_should_match";
    static final String COMBINATION = "combination";
    static final String FIELD_CHECKSUM = "checksum";
    static final String FIELD_CHUNK_ID = "chunkId";
    static final String FIELD_CHUNK_ORDER = "chunkOrder";
    static final String FIELD_CONTENT = "content";
    static final String FIELD_CREATED_AT = "createdAt";
    static final String FIELD_DOCUMENT_CHECKSUM = "documentChecksum";
    static final String FIELD_DOCUMENT_ID = "documentId";
    static final String FIELD_EMBEDDING = "embedding";
    static final String FIELD_EMBEDDING_DIMENSION = "embeddingDimension";
    static final String FIELD_EMBEDDING_ID = "embeddingId";
    static final String FIELD_EMBEDDING_MODEL = "embeddingModel";
    static final String FIELD_LANGUAGE = "language";
    static final String FIELD_METADATA = "metadata";
    static final String FIELD_OWNER_ID = "ownerId";
    static final String FIELD_PAGE_NUMBER = "pageNumber";
    static final String FIELD_PARENT_CHUNK_ID = "parentChunkId";
    static final String FIELD_SECTION = "section";
    static final String FIELD_SOURCE = "source";
    static final String FIELD_TITLE = "title";
    static final String FILTER = "filter";
    static final String HITS = "hits";
    static final String INDEX = "index";
    static final String KNN = "knn";
    static final String MUST = "must";
    static final String POST = "POST";
    static final String PUT = "PUT";
    static final String QUERY = "query";
    static final String REFRESH = "refresh";
    static final String SIZE = "size";
    static final String SOURCE = "_source";
    static final String TECHNIQUE = "technique";
    static final String TERM = "term";
    static final String TERMS = "terms";

    private OpenSearchFields() {}
}
