CREATE TABLE curation.memory_setting
(
    id              BOOLEAN PRIMARY KEY DEFAULT TRUE CHECK (id),
    enabled         BOOLEAN NOT NULL DEFAULT FALSE,
    cron            VARCHAR(100),
    zone            VARCHAR(50) NOT NULL DEFAULT 'UTC',
    llm_model_id    UUID,
    timeout_seconds INTEGER NOT NULL DEFAULT 300 CHECK (timeout_seconds > 0),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (cron IS NULL OR btrim(cron) <> ''),
    CHECK (btrim(zone) <> ''),
    CHECK (NOT enabled OR llm_model_id IS NOT NULL),
    CHECK (updated_at >= created_at)
);

INSERT INTO curation.memory_setting (id) VALUES (TRUE);

CREATE TABLE curation.memory_run
(
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    trigger_type          VARCHAR(20) NOT NULL CHECK (trigger_type IN ('SCHEDULE', 'MANUAL')),
    scheduled_at          TIMESTAMPTZ,
    llm_model_id          UUID,
    timeout_seconds       INTEGER NOT NULL CHECK (timeout_seconds > 0),
    status                VARCHAR(20) NOT NULL CHECK (status IN ('RUNNING', 'SUCCEEDED', 'FAILED')),
    learning_status       VARCHAR(20) CHECK (learning_status IN ('SUCCEEDED', 'FAILED')),
    learning_result       JSONB,
    learning_error        TEXT,
    maintenance_status    VARCHAR(20) CHECK (maintenance_status IN ('SUCCEEDED', 'FAILED')),
    maintenance_result    JSONB,
    maintenance_error     TEXT,
    error_message         TEXT,
    started_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at           TIMESTAMPTZ,
    CHECK ((trigger_type = 'SCHEDULE') = (scheduled_at IS NOT NULL)),
    CHECK ((status = 'RUNNING') = (finished_at IS NULL)),
    CHECK (finished_at IS NULL OR finished_at >= started_at)
);

CREATE UNIQUE INDEX uq_memory_run_running ON curation.memory_run ((status)) WHERE status = 'RUNNING';
CREATE UNIQUE INDEX uq_memory_run_scheduled ON curation.memory_run (scheduled_at) WHERE scheduled_at IS NOT NULL;
CREATE INDEX idx_memory_run_started ON curation.memory_run (started_at DESC);

CREATE TABLE curation.memory_analysis
(
    target_type   VARCHAR(20) NOT NULL CHECK (target_type IN ('EXPERIENCE', 'MEMORY')),
    target_id     UUID NOT NULL,
    evidence_key  TEXT NOT NULL,
    analyzed_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (target_type, target_id)
);
