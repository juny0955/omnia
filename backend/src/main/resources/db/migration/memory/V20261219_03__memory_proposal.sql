CREATE TABLE memory.proposal
(
    id          UUID PRIMARY KEY,
    action      TEXT        NOT NULL,
    origin      TEXT        NOT NULL,
    status      TEXT        NOT NULL,
    version     INTEGER     NOT NULL,
    reason      TEXT        NOT NULL,
    before_text TEXT        NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL,
    decided_at  TIMESTAMPTZ,

    CHECK (action IN ('EDIT', 'SCOPE', 'MERGE', 'SPLIT', 'SUSPEND', 'ARCHIVE')),
    CHECK (origin IN ('ADMIN', 'ANALYZER')),
    CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED'))
);

CREATE INDEX idx_proposal_status ON memory.proposal (status, created_at);

-- 제안을 만들 때 본 원본 버전. 승인 시점의 버전과 다르면 적용하지 않는다.
CREATE TABLE memory.proposal_source
(
    proposal_id    UUID    NOT NULL REFERENCES memory.proposal (id),
    memory_id      UUID    NOT NULL REFERENCES memory.memory (id),
    memory_version INTEGER NOT NULL,
    PRIMARY KEY (proposal_id, memory_id)
);

CREATE INDEX idx_proposal_source_memory ON memory.proposal_source (memory_id);

-- 승인하면 만들어진(또는 수정된) 기억을 memory_id로 이어 둔다.
CREATE TABLE memory.proposal_output
(
    proposal_id UUID    NOT NULL REFERENCES memory.proposal (id),
    position    INTEGER NOT NULL,
    title       TEXT    NOT NULL,
    content     TEXT    NOT NULL,
    scope       TEXT    NOT NULL,
    scope_key   TEXT,
    memory_id   UUID REFERENCES memory.memory (id),
    PRIMARY KEY (proposal_id, position),

    CHECK (scope IN ('GLOBAL', 'PROJECT', 'MACHINE', 'TOOL')),
    CHECK ((scope = 'GLOBAL') = (scope_key IS NULL))
);

CREATE TABLE memory.proposal_evidence
(
    proposal_id   UUID NOT NULL REFERENCES memory.proposal (id),
    experience_id UUID NOT NULL REFERENCES memory.experience (id),
    PRIMARY KEY (proposal_id, experience_id)
);

-- target_id는 제안 id 또는 후보 기억 id라 FK를 걸지 않는다.
CREATE TABLE memory.proposal_history
(
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    target_id  UUID        NOT NULL,
    version    INTEGER     NOT NULL,
    event      TEXT        NOT NULL,
    actor      TEXT        NOT NULL,
    note       TEXT,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_proposal_history_target ON memory.proposal_history (target_id, created_at);
