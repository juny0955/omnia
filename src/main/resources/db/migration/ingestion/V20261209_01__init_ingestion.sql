CREATE SCHEMA IF NOT EXISTS ingestion;

-- 수집 원본
CREATE TABLE ingestion.inbox
(
    id            UUID PRIMARY KEY     DEFAULT gen_random_uuid(),
    title         TEXT,
    content       TEXT        NOT NULL,
    content_type  VARCHAR(50) NOT NULL DEFAULT 'TEXT',
    metadata      JSONB       NOT NULL DEFAULT '{}',
    submitted_by  UUID        NOT NULL,
    status        VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempt_count INTEGER     NOT NULL DEFAULT 0,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    started_at    TIMESTAMPTZ,      -- 처리 시작 시각
    processed_at  TIMESTAMPTZ,      -- 처리 확정 시각
    expires_at    TIMESTAMPTZ NOT NULL DEFAULT (now() + INTERVAL '30 days'),

    CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'REJECTED', 'FAILED')),
    CHECK (attempt_count >= 0),
    CHECK (expires_at > created_at),
    CHECK (started_at >= created_at),
    CHECK (processed_at >= created_at),
    CHECK (
        (status = 'PROCESSING') = (started_at IS NOT NULL)
    ),
    CHECK (
        (status IN ('COMPLETED', 'REJECTED'))
            = (processed_at IS NOT NULL)
    )
);

-- 처리 이력
CREATE TABLE ingestion.history
(
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    inbox_id      UUID        NOT NULL,
    processed_by  UUID        NOT NULL,
    attempt       INTEGER     NOT NULL,
    status        VARCHAR(20) NOT NULL,
    reason        TEXT,
    error_message TEXT,
    started_at    TIMESTAMPTZ NOT NULL,
    finished_at   TIMESTAMPTZ NOT NULL,

    UNIQUE (inbox_id, attempt),
    CHECK (attempt > 0),
    CHECK (finished_at >= started_at),
    CHECK (status IN ('COMPLETED', 'REJECTED', 'FAILED')),
    CHECK (status <> 'FAILED' OR error_message IS NOT NULL AND btrim(error_message) <> ''),
    CHECK (status <> 'REJECTED' OR reason IS NOT NULL AND btrim(reason) <> '')
);

-- 도메인별 처리 결과
CREATE TABLE ingestion.results
(
    id            UUID PRIMARY KEY     DEFAULT gen_random_uuid(),
    history_id    UUID        NOT NULL
        REFERENCES ingestion.history (id),
    target_domain VARCHAR(50) NOT NULL,
    target_type   VARCHAR(50) NOT NULL,
    target_id     UUID        NOT NULL,
    operation     VARCHAR(20) NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),

    CHECK (operation IN ('CREATE', 'UPDATE', 'DELETE', 'UNCHANGED'))
);

-- 처리 대기 데이터 조회
CREATE INDEX idx_inbox_pending
    ON ingestion.inbox (created_at) WHERE status = 'PENDING';

-- 보존 기간 만료 데이터 조회
CREATE INDEX idx_inbox_expires
    ON ingestion.inbox (expires_at) WHERE status IN ('COMPLETED', 'REJECTED');

CREATE INDEX idx_results_history
    ON ingestion.results (history_id);