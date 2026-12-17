-- NULL은 DB 재정의가 없다는 뜻이다. 세부 범위는 애플리케이션에서 검증한다.
ALTER TABLE curation.setting
    ADD COLUMN decision_enabled BOOLEAN,
    ADD COLUMN reject_below DOUBLE PRECISION,
    ADD COLUMN domain_threshold DOUBLE PRECISION,
    ADD COLUMN project_threshold DOUBLE PRECISION,
    ADD COLUMN max_consecutive_failures INTEGER,
    ADD COLUMN max_changes INTEGER,
    ADD CHECK (reject_below IS NULL OR (reject_below >= 0 AND reject_below < 1)),
    ADD CHECK (domain_threshold IS NULL OR (domain_threshold >= 0 AND domain_threshold <= 1)),
    ADD CHECK (project_threshold IS NULL OR (project_threshold >= 0 AND project_threshold <= 1)),
    ADD CHECK (max_consecutive_failures IS NULL OR max_consecutive_failures > 0),
    ADD CHECK (max_changes IS NULL OR max_changes > 0);
