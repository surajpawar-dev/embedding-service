UPDATE embedding_jobs SET document_checksum = repeat('a', 64)
WHERE id = '30000000-0000-0000-0000-000000000001';

INSERT INTO outbox_events (id, aggregate_id, event_type, destination, message_group,
                           deduplication_id, payload, status, attempts, next_attempt_at,
                           last_error, created_at, sent_at)
VALUES ('30000000-0000-0000-0005-000000000001', '20000000-0000-0000-0000-000000000001',
        'EMBEDDING_CREATED', 'embedding-created', 'doc-1', 'doc-1-embedded',
        '{"documentId":"doc-1"}', 'SENT', 1, now(), NULL, now(), now());
