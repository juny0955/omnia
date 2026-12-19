CREATE SCHEMA IF NOT EXISTS memory;

CREATE TABLE memory.memory
(
    id         UUID PRIMARY KEY,
    title      TEXT        NOT NULL,
    content    TEXT        NOT NULL,
    scope      TEXT        NOT NULL,
    scope_key  TEXT,
    status     TEXT        NOT NULL,
    version    INTEGER     NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CHECK (scope IN ('GLOBAL', 'PROJECT', 'MACHINE', 'TOOL')),
    CHECK ((scope = 'GLOBAL') = (scope_key IS NULL)),
    CHECK (status IN ('CANDIDATE', 'ACTIVE', 'REJECTED', 'SUSPENDED', 'ARCHIVED'))
);

CREATE INDEX idx_memory_status_scope ON memory.memory (status, scope, scope_key);

CREATE TABLE memory.experience
(
    id          UUID PRIMARY KEY,
    type        TEXT        NOT NULL,
    context     TEXT        NOT NULL,
    observation TEXT        NOT NULL,
    feedback    TEXT,
    project_id  UUID,
    task_id     UUID,
    agent_id    UUID,
    created_at  TIMESTAMPTZ NOT NULL,

    CHECK (type IN ('PREFERENCE', 'CORRECTION', 'SUCCESS', 'FAILURE', 'EXCEPTION', 'FEEDBACK'))
);

CREATE INDEX idx_experience_created_at ON memory.experience (created_at DESC);

CREATE TABLE memory.evidence
(
    memory_id     UUID NOT NULL REFERENCES memory.memory (id),
    experience_id UUID NOT NULL REFERENCES memory.experience (id),
    PRIMARY KEY (memory_id, experience_id)
);

CREATE TABLE memory.revision
(
    id         UUID PRIMARY KEY,
    memory_id  UUID        NOT NULL REFERENCES memory.memory (id),
    version    INTEGER     NOT NULL,
    action     TEXT        NOT NULL,
    title      TEXT        NOT NULL,
    content    TEXT        NOT NULL,
    scope      TEXT        NOT NULL,
    scope_key  TEXT,
    status     TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,

    UNIQUE (memory_id, version)
);
