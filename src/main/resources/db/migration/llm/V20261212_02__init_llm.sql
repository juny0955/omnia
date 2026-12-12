CREATE SCHEMA IF NOT EXISTS llm;

CREATE TABLE llm.provider
(
    id          UUID PRIMARY KEY      DEFAULT gen_random_uuid(),
    name        VARCHAR(100) NOT NULL UNIQUE,
    api_type    VARCHAR(30)  NOT NULL,
    base_url    VARCHAR(500),
    api_key     BYTEA        NOT NULL,
    enabled     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CHECK (btrim(name) <> ''),
    CHECK (btrim(api_type) <> ''),
    CHECK (base_url IS NULL OR btrim(base_url) <> ''),
    CHECK (octet_length(api_key) > 0),
    CHECK (updated_at >= created_at)
);

CREATE TABLE llm.model
(
    id               UUID PRIMARY KEY      DEFAULT gen_random_uuid(),
    provider_id      UUID         NOT NULL REFERENCES llm.provider (id),
    model_identifier VARCHAR(200) NOT NULL,
    enabled          BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),

    UNIQUE (provider_id, model_identifier),

    CHECK (btrim(model_identifier) <> ''),
    CHECK (updated_at >= created_at)
);