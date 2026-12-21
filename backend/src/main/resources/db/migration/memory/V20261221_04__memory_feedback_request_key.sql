ALTER TABLE memory.feedback DROP CONSTRAINT feedback_memory_id_memory_version_source_key;
ALTER TABLE memory.feedback ADD COLUMN request_key TEXT, ADD COLUMN task_id UUID;
UPDATE memory.feedback SET request_key = 'legacy:' || id::text;
ALTER TABLE memory.feedback ALTER COLUMN request_key SET NOT NULL;
ALTER TABLE memory.feedback ADD CONSTRAINT feedback_source_request_key_key UNIQUE (source, request_key);
