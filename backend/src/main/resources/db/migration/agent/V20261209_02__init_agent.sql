CREATE SCHEMA IF NOT EXISTS agent;

-- 에이전트 식별
CREATE TABLE agent.agent
(
    id          UUID PRIMARY KEY      DEFAULT gen_random_uuid(),
    name        VARCHAR(100) NOT NULL UNIQUE,
    description TEXT,
    status      VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CHECK (status IN ('ACTIVE', 'DISABLED'))
);

-- 인증정보
CREATE TABLE agent.credential
(
    id         UUID PRIMARY KEY     DEFAULT gen_random_uuid(),
    agent_id   UUID        NOT NULL REFERENCES agent.agent (id),
    token_hash TEXT        NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_credential_agent
    ON agent.credential (agent_id) WHERE revoked_at IS NULL;

-- 권한
CREATE TABLE agent.permission
(
    agent_id   UUID         NOT NULL REFERENCES agent.agent (id),
    permission VARCHAR(100) NOT NULL,
    PRIMARY KEY (agent_id, permission)
);
