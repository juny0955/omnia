DELETE FROM registry.asset WHERE target = 'HERMES';

ALTER TABLE registry.asset DROP CONSTRAINT asset_target_check;
ALTER TABLE registry.asset ADD CONSTRAINT asset_target_check CHECK (target IN ('COMMON', 'CLAUDE_CODE', 'CODEX'));
