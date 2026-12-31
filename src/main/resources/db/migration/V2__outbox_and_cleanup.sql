-- Events are written here in the same transaction as the job that produced them and sent to SQS
-- by the outbox relay, so a crash between the database commit and the SQS call loses nothing.
CREATE TABLE IF NOT EXISTS outbox_events (
    id UUID PRIMARY KEY,
    aggregate_id UUID NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    destination VARCHAR(512) NOT NULL,
    message_group VARCHAR(128),
    deduplication_id VARCHAR(128),
    payload TEXT NOT NULL,
    status VARCHAR(16) NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL,
    last_error TEXT,
    created_at TIMESTAMPTZ NOT NULL,
    sent_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_outbox_events_pending
    ON outbox_events (next_attempt_at)
    WHERE status = 'PENDING';
CREATE INDEX IF NOT EXISTS idx_outbox_events_sent_at ON outbox_events (sent_at);

-- Retries are recorded in failure_logs; this table was never written.
DROP TABLE IF EXISTS retry_logs;

-- The checksum of the document version a job embedded, so a repeated document-ready message for
-- the same version can be skipped.
ALTER TABLE embedding_jobs ADD COLUMN IF NOT EXISTS document_checksum VARCHAR(128);
CREATE INDEX IF NOT EXISTS idx_embedding_jobs_document_created
    ON embedding_jobs (document_id, created_at DESC);
