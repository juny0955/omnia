CREATE SCHEMA IF NOT EXISTS telemetry;

CREATE TABLE telemetry.mcp_call
(
    id             UUID PRIMARY KEY,
    tool_name      TEXT        NOT NULL,
    agent_id       UUID,
    status         TEXT        NOT NULL,
    error_type     TEXT,
    duration_ms    BIGINT      NOT NULL,
    request_bytes  INTEGER     NOT NULL,
    response_bytes INTEGER     NOT NULL,
    result_count   INTEGER,
    server_version TEXT        NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL,

    CHECK (status IN ('SUCCEEDED', 'FAILED', 'DENIED'))
);

CREATE INDEX idx_mcp_call_created_at ON telemetry.mcp_call (created_at);
CREATE INDEX idx_mcp_call_tool_created_at ON telemetry.mcp_call (tool_name, created_at);
CREATE INDEX idx_mcp_call_agent_created_at ON telemetry.mcp_call (agent_id, created_at);
