-- 판단 대상. 다른 모듈의 값이므로 FK를 걸지 않으며, NULL이면 연결할 대상이 없는 호출이다.
ALTER TABLE decision.history
    ADD COLUMN subject_type VARCHAR(50),
    ADD COLUMN subject_id   UUID,
    ADD CHECK ((subject_type IS NULL) = (subject_id IS NULL)),
    ADD CHECK (subject_type IS NULL OR btrim(subject_type) <> '');

CREATE INDEX idx_history_subject
    ON decision.history (subject_type, subject_id) WHERE subject_id IS NOT NULL;
