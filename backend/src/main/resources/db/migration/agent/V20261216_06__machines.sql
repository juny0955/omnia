CREATE TABLE agent.machine (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(100) NOT NULL UNIQUE,
    description TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'DISABLED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE agent.machine_credential (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    machine_id UUID NOT NULL REFERENCES agent.machine(id),
    token_hash TEXT NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_machine_credential_machine ON agent.machine_credential (machine_id) WHERE revoked_at IS NULL;
ALTER TABLE agent.agent ADD COLUMN machine_id UUID REFERENCES agent.machine(id);
DELETE FROM registry.asset_access;
ALTER TABLE registry.asset_access RENAME COLUMN agent_id TO machine_id;
