DELETE FROM registry.asset WHERE type = 'PROMPT';

ALTER TABLE registry.asset DROP CONSTRAINT asset_type_name_key;
ALTER TABLE registry.asset ADD COLUMN target VARCHAR(30) NOT NULL DEFAULT 'COMMON';
ALTER TABLE registry.asset ADD CONSTRAINT asset_type_target_name_key UNIQUE (type, target, name);
ALTER TABLE registry.asset ADD CONSTRAINT asset_kind_check CHECK (type IN ('SKILL', 'INSTRUCTION', 'MCP', 'HOOK', 'PLUGIN'));
ALTER TABLE registry.asset ADD CONSTRAINT asset_target_check CHECK (target IN ('COMMON', 'CLAUDE_CODE', 'CODEX', 'HERMES'));
ALTER TABLE registry.asset ADD CONSTRAINT asset_target_required_check CHECK (type NOT IN ('HOOK', 'PLUGIN') OR target <> 'COMMON');

ALTER TABLE registry.asset_version DROP COLUMN body;
CREATE TABLE registry.asset_file (
    asset_id UUID NOT NULL,
    version INTEGER NOT NULL,
    path TEXT NOT NULL,
    content TEXT NOT NULL,
    PRIMARY KEY (asset_id, version, path),
    FOREIGN KEY (asset_id, version) REFERENCES registry.asset_version (asset_id, version) ON DELETE CASCADE
);

ALTER TABLE runtime.profile ALTER COLUMN prompt_asset_id DROP NOT NULL;
