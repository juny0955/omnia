CREATE TABLE memory.feedback
(
    id             UUID PRIMARY KEY,
    memory_id      UUID        NOT NULL REFERENCES memory.memory (id),
    memory_version INTEGER     NOT NULL CHECK (memory_version >= 1),
    task_id        UUID,
    submitter_type TEXT        NOT NULL CHECK (submitter_type IN ('USER', 'AGENT')),
    submitter_id   UUID,
    source         TEXT        NOT NULL CHECK (source IN ('MCP', 'ADMIN')),
    outcome        TEXT        NOT NULL CHECK (outcome IN
                                               ('HELPFUL', 'IRRELEVANT', 'INCORRECT', 'OUTDATED', 'CORRECTED', 'NOT_APPLIED')),
    reason         TEXT        NOT NULL DEFAULT '' CHECK (char_length(reason) <= 200),
    dedup_key      TEXT        NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK ((submitter_type = 'AGENT') = (submitter_id IS NOT NULL))
);

-- 같은 제출 주체가 같은 버전에 같은 작업·요청으로 다시 보내도 한 번만 기록한다.
CREATE UNIQUE INDEX uq_feedback_dedup ON memory.feedback
    (memory_id, memory_version, submitter_type, COALESCE(submitter_id, '00000000-0000-0000-0000-000000000000'), dedup_key);
CREATE INDEX idx_feedback_memory ON memory.feedback (memory_id, memory_version);

CREATE TABLE memory.learning_experience
(
    experience_id UUID PRIMARY KEY REFERENCES memory.experience (id),
    dedup_key     TEXT        NOT NULL,
    task_key      TEXT        NOT NULL,
    status        TEXT        NOT NULL CHECK (status IN ('COUNTED', 'DUPLICATE')),
    resolution    TEXT CHECK (resolution IN ('PROPOSED', 'ATTACHED', 'FINDING', 'SUPPRESSED')),
    basis         TEXT CHECK (basis IN ('EXPLICIT', 'INFERRED')),
    memory_id     UUID,
    finding_id    UUID,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- 같은 내용의 경험은 한 번만 근거로 센다.
CREATE UNIQUE INDEX uq_learning_experience_counted ON memory.learning_experience (dedup_key) WHERE status = 'COUNTED';
CREATE INDEX idx_learning_experience_pending ON memory.learning_experience (created_at)
    WHERE status = 'COUNTED' AND resolution IS NULL;

CREATE TABLE memory.learning_finding
(
    id         UUID PRIMARY KEY,
    kind       TEXT        NOT NULL CHECK (kind IN ('SUPPORT', 'CONFLICT', 'EXCEPTION')),
    memory_id  UUID        NOT NULL REFERENCES memory.memory (id),
    reason     TEXT        NOT NULL DEFAULT '',
    status     TEXT        NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'DISMISSED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_learning_finding_open ON memory.learning_finding (created_at) WHERE status = 'OPEN';
