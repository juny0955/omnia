-- 기존 행이 없어 기본값 없이 NOT NULL로 추가한다.
ALTER TABLE memory.feedback
    ADD COLUMN outcome TEXT NOT NULL,
    ADD COLUMN reason  TEXT,
    ADD CONSTRAINT feedback_outcome_check CHECK (outcome IN ('HELPFUL', 'IRRELEVANT', 'INCORRECT', 'OUTDATED', 'CORRECTED'));
