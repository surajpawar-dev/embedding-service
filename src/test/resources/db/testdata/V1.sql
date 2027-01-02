-- Rows as they stood after V1, so later migrations are tested over real data.
INSERT INTO embedding_jobs (id, document_id, total_chunks, completed_chunks, failed_chunks,
                            embedding_model, embedding_dimension, status, correlation_id,
                            created_at, updated_at, completed_at)
VALUES ('30000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000001', 2, 1, 1,
        'nomic-embed-text', 768, 'PARTIALLY_COMPLETED', 'corr-1', now(), now(), now());

INSERT INTO embedding_status (id, job_id, document_id, chunk_id, embedding_id, embedding_model,
                              embedding_dimension, checksum, status, opensearch_index,
                              opensearch_document_id, attempt_count, error_code, error_message,
                              created_at, updated_at, completed_at)
VALUES ('30000000-0000-0000-0001-000000000001', '30000000-0000-0000-0000-000000000001',
        '20000000-0000-0000-0000-000000000001', '20000000-0000-0000-0001-000000000001',
        '30000000-0000-0000-0009-000000000001', 'nomic-embed-text', 768, repeat('c', 64),
        'COMPLETED', 'document-chunks', 'chunk-1', 1, NULL, NULL, now(), now(), now()),
       ('30000000-0000-0000-0001-000000000002', '30000000-0000-0000-0000-000000000001',
        '20000000-0000-0000-0000-000000000001', '20000000-0000-0000-0001-000000000002', NULL,
        'nomic-embed-text', 768, repeat('d', 64), 'FAILED', NULL, NULL, 3, 'MODEL_TIMEOUT',
        'The model did not answer', now(), now(), NULL);

INSERT INTO embedding_audit (id, job_id, chunk_id, document_id, action, status_before,
                             status_after, details, correlation_id, created_at)
VALUES ('30000000-0000-0000-0002-000000000001', '30000000-0000-0000-0000-000000000001',
        '20000000-0000-0000-0001-000000000001', '20000000-0000-0000-0000-000000000001',
        'EMBEDDED', 'PENDING', 'COMPLETED', NULL, 'corr-1', now());

-- V2 drops retry_logs, so this row checks that the drop works with data in it.
INSERT INTO retry_logs (id, job_id, chunk_id, attempt_number, retry_reason, error_message,
                        next_retry_at, created_at)
VALUES ('30000000-0000-0000-0003-000000000001', '30000000-0000-0000-0000-000000000001',
        '20000000-0000-0000-0001-000000000002', 1, 'MODEL_TIMEOUT', NULL, now(), now());

INSERT INTO failure_logs (id, job_id, document_id, chunk_id, failure_stage, error_code,
                          error_message, stack_trace, payload, permanent, created_at)
VALUES ('30000000-0000-0000-0004-000000000001', '30000000-0000-0000-0000-000000000001',
        '20000000-0000-0000-0000-000000000001', '20000000-0000-0000-0001-000000000002',
        'EMBEDDING', 'MODEL_TIMEOUT', 'The model did not answer', NULL, NULL, TRUE, now());
