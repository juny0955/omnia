-- 메모리 도메인을 새 모델로 재구성한다. 기존 memory 스키마의 데이터는 폐기한다.
DROP SCHEMA memory CASCADE;
CREATE SCHEMA memory;

CREATE TABLE memory.memory
(
    id         UUID PRIMARY KEY,
    title      TEXT        NOT NULL,
    content    TEXT        NOT NULL,
    scope      TEXT        NOT NULL,
    scope_key  TEXT,
    status     TEXT        NOT NULL,
    version    INTEGER     NOT NULL CHECK (version >= 1),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CHECK (scope IN ('GLOBAL', 'MACHINE', 'PROJECT')),
    CHECK ((scope = 'GLOBAL') = (scope_key IS NULL)),
    CHECK (status IN ('ACTIVE', 'SUSPENDED', 'ARCHIVED'))
);

CREATE INDEX idx_memory_status_scope ON memory.memory (status, scope, scope_key);

CREATE TABLE memory.experience
(
    id          UUID PRIMARY KEY,
    type        TEXT        NOT NULL,
    context     TEXT        NOT NULL,
    observation TEXT        NOT NULL,
    feedback    TEXT,
    project_id  UUID,
    task_id     UUID,
    agent_id    UUID,
    status      TEXT        NOT NULL DEFAULT 'PENDING',
    reason      TEXT,
    created_at  TIMESTAMPTZ NOT NULL,

    CHECK (type IN ('PREFERENCE', 'CORRECTION', 'SUCCESS', 'FAILURE', 'EXCEPTION', 'FEEDBACK')),
    CHECK (status IN ('PENDING', 'DEFERRED', 'FAILED', 'EXCLUDED', 'DONE'))
);

CREATE INDEX idx_experience_created_at ON memory.experience (created_at DESC);
CREATE INDEX idx_experience_pending ON memory.experience (created_at) WHERE status = 'PENDING';

-- 기억의 모든 변경은 제안으로 시작한다. CREATE는 대상 기억이 없고, 승인되면 memory_id가 채워진다.
CREATE TABLE memory.proposal
(
    id            UUID PRIMARY KEY,
    action        TEXT        NOT NULL,
    memory_id     UUID REFERENCES memory.memory (id),
    base_version  INTEGER,
    status        TEXT        NOT NULL,
    user_authored BOOLEAN     NOT NULL,
    title         TEXT        NOT NULL,
    content       TEXT        NOT NULL,
    scope         TEXT        NOT NULL,
    scope_key     TEXT,
    reason        TEXT        NOT NULL,
    version       INTEGER     NOT NULL CHECK (version >= 1),
    created_at    TIMESTAMPTZ NOT NULL,
    updated_at    TIMESTAMPTZ NOT NULL,
    decided_at    TIMESTAMPTZ,

    CHECK (action IN ('CREATE', 'EDIT', 'SUSPEND', 'RESUME', 'ARCHIVE')),
    CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CHECK (scope IN ('GLOBAL', 'MACHINE', 'PROJECT')),
    CHECK ((scope = 'GLOBAL') = (scope_key IS NULL)),
    -- CREATE만 대상 기억과 기준 version이 없다. 승인된 CREATE는 만들어진 기억을 가리킨다.
    CHECK ((action = 'CREATE') = (base_version IS NULL)),
    CHECK (action = 'CREATE' OR memory_id IS NOT NULL)
);

CREATE INDEX idx_proposal_status ON memory.proposal (status, created_at);
CREATE INDEX idx_proposal_memory ON memory.proposal (memory_id);
-- 한 기억에는 검토 중인 제안을 하나만 둔다.
CREATE UNIQUE INDEX uq_proposal_pending_memory ON memory.proposal (memory_id) WHERE status = 'PENDING';

CREATE TABLE memory.evidence
(
    proposal_id   UUID NOT NULL REFERENCES memory.proposal (id),
    experience_id UUID NOT NULL REFERENCES memory.experience (id),
    PRIMARY KEY (proposal_id, experience_id)
);

CREATE INDEX idx_evidence_experience ON memory.evidence (experience_id);

-- 승인되어 적용된 변경의 기억별 version 이력. proposal_id가 없으면 관리자가 기억을 직접 바꾼 것이다.
CREATE TABLE memory.revision
(
    id          UUID PRIMARY KEY,
    memory_id   UUID        NOT NULL REFERENCES memory.memory (id),
    version     INTEGER     NOT NULL,
    proposal_id UUID REFERENCES memory.proposal (id),
    action      TEXT        NOT NULL,
    title       TEXT        NOT NULL,
    content     TEXT        NOT NULL,
    scope       TEXT        NOT NULL,
    scope_key   TEXT,
    status      TEXT        NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,

    UNIQUE (memory_id, version)
);

-- 에이전트가 기억을 적용했다는 기록. 같은 출처가 같은 version을 다시 보고해도 한 번만 남는다.
CREATE TABLE memory.feedback
(
    id             UUID PRIMARY KEY,
    memory_id      UUID        NOT NULL REFERENCES memory.memory (id),
    memory_version INTEGER     NOT NULL CHECK (memory_version >= 1),
    source         TEXT        NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),

    UNIQUE (memory_id, memory_version, source)
);
