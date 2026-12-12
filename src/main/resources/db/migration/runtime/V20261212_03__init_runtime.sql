CREATE SCHEMA IF NOT EXISTS runtime;

-- 내부 에이전트 실행 프로필. 한 에이전트가 여러 프로필(모델·프롬프트·주기 조합)을 가질 수 있다.
-- agent_id, llm_model_id, prompt_asset_id는 다른 모듈 테이블이므로 FK를 걸지 않는다.
-- interval_seconds는 스케줄 실행에만 쓰며 NULL이면 스케줄 대상이 아니다. 웹훅·이벤트 등 다른 트리거 설정은 필요할 때 따로 둔다.
CREATE TABLE runtime.profile
(
    id                   UUID PRIMARY KEY      DEFAULT gen_random_uuid(),
    agent_id             UUID         NOT NULL,
    name                 VARCHAR(100) NOT NULL,
    kind                 VARCHAR(30)  NOT NULL,
    llm_model_id         UUID         NOT NULL,
    prompt_asset_id      UUID         NOT NULL,
    interval_seconds     INTEGER,
    max_items_per_run    INTEGER      NOT NULL,
    item_timeout_seconds INTEGER      NOT NULL,
    enabled              BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),

    UNIQUE (agent_id, name),
    CHECK (btrim(name) <> ''),
    CHECK (btrim(kind) <> ''),
    CHECK (interval_seconds IS NULL OR interval_seconds > 0),
    CHECK (max_items_per_run > 0),
    CHECK (item_timeout_seconds > 0),
    CHECK (updated_at >= created_at)
);

-- 실행 이력. llm_model_id, model, prompt_asset_id, prompt_version은 실행 시작 시점에 고정한 값이며 LLM을 쓰지 않거나 설정을 읽기 전에 끝난 실행은 비운다.
-- llm_model_id는 모델이 삭제돼도 이력이 남도록 FK 없이 두고, 당시 모델 식별자를 model에 따로 남긴다.
CREATE TABLE runtime.run
(
    id             UUID PRIMARY KEY     DEFAULT gen_random_uuid(),
    agent_id       UUID        NOT NULL,
    profile_id     UUID        NOT NULL,
    kind           VARCHAR(30) NOT NULL,
    trigger_type   VARCHAR(20) NOT NULL,
    llm_model_id   UUID,
    model          VARCHAR(200),
    prompt_asset_id UUID,
    prompt_version INTEGER,
    status         VARCHAR(20) NOT NULL,
    started_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at    TIMESTAMPTZ,
    error_message  TEXT,

    CHECK (btrim(kind) <> ''),
    CHECK (btrim(trigger_type) <> ''),
    CHECK (prompt_version IS NULL OR prompt_version >= 1),
    CHECK (status IN ('RUNNING', 'SUCCEEDED', 'FAILED', 'SKIPPED', 'ABORTED')),
    CHECK ((status = 'RUNNING') = (finished_at IS NULL)),
    CHECK (finished_at IS NULL OR finished_at >= started_at)
);

CREATE INDEX idx_run_agent_started ON runtime.run (agent_id, started_at DESC);
CREATE INDEX idx_run_profile_started ON runtime.run (profile_id, started_at DESC);
CREATE INDEX idx_run_started ON runtime.run (started_at DESC);

-- 실행에서 처리한 대상 하나당 한 행. 토큰은 LLM을 쓰지 않는 종류에서는 비운다.
CREATE TABLE runtime.run_item
(
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    run_id        UUID        NOT NULL
        REFERENCES runtime.run (id) ON DELETE CASCADE,
    subject_type  VARCHAR(30) NOT NULL,
    subject_id    UUID        NOT NULL,
    outcome       VARCHAR(20) NOT NULL,
    result        VARCHAR(30),
    error_message TEXT,
    started_at    TIMESTAMPTZ NOT NULL,
    finished_at   TIMESTAMPTZ NOT NULL,
    input_tokens  INTEGER,
    output_tokens INTEGER,

    CHECK (btrim(subject_type) <> ''),
    CHECK (outcome IN ('SUCCEEDED', 'FAILED')),
    CHECK (finished_at >= started_at),
    CHECK (input_tokens IS NULL OR input_tokens >= 0),
    CHECK (output_tokens IS NULL OR output_tokens >= 0)
);

CREATE INDEX idx_run_item_run ON runtime.run_item (run_id, started_at);
CREATE INDEX idx_run_item_subject ON runtime.run_item (subject_type, subject_id);
