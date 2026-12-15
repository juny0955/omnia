DROP INDEX ingestion.idx_inbox_expires;
ALTER TABLE ingestion.inbox DROP COLUMN expires_at;
