ALTER TABLE llm.provider ALTER COLUMN api_key DROP NOT NULL;
ALTER TABLE llm.provider DROP CONSTRAINT provider_api_key_check;
ALTER TABLE llm.provider ADD CONSTRAINT provider_api_key_check CHECK (api_key IS NULL OR octet_length(api_key) > 0);
