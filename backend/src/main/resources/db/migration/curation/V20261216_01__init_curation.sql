CREATE SCHEMA IF NOT EXISTS curation;

-- 큐레이션 설정. 전체에 하나뿐이라 id를 TRUE로 고정한 단일 행이며 마이그레이션이 꺼진 상태로 만든다.
-- llm_model_id, agent_id는 다른 모듈의 값이므로 FK를 걸지 않는다.
-- agent_id가 NULL이면 Omnia가 LLM을 직접 호출하는 내장 실행이고, 값이 있으면 그 외부 에이전트가 정리를 맡는다.
-- 크론식은 Spring CronExpression(6필드) 형식이며 값 검증은 애플리케이션에서 한다. cron이 NULL이면 수동 실행만 된다.
CREATE TABLE curation.setting
(
    id                   BOOLEAN PRIMARY KEY  DEFAULT TRUE,
    enabled              BOOLEAN     NOT NULL DEFAULT FALSE,
    llm_model_id         UUID,
    agent_id             UUID,
    cron                 VARCHAR(100),
    zone                 VARCHAR(50) NOT NULL DEFAULT 'Asia/Seoul',
    max_items_per_run    INTEGER     NOT NULL DEFAULT 10,
    item_timeout_seconds INTEGER     NOT NULL DEFAULT 300,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT now(),

    CHECK (id),
    CHECK (cron IS NULL OR btrim(cron) <> ''),
    CHECK (btrim(zone) <> ''),
    CHECK (max_items_per_run > 0),
    CHECK (item_timeout_seconds > 0),
    CHECK (updated_at >= created_at),
    -- 켜려면 실행 주체가 갖춰져야 한다. 내장 실행은 모델이 필요하고, 외부 에이전트는 모델이 필요 없다.
    CHECK (NOT enabled OR agent_id IS NOT NULL OR llm_model_id IS NOT NULL)
);

INSERT INTO curation.setting (id) VALUES (TRUE);

-- 도메인별 지침 버전. 고칠 때마다 행을 쌓고 가장 높은 version이 현재 지침이다. 행이 없으면 코드의 기본 지침을 쓴다.
-- body가 NULL인 행은 "기본값으로 복원"을 뜻하며 이력을 남기기 위해 행으로 쌓는다.
CREATE TABLE curation.instruction
(
    domain     VARCHAR(30) NOT NULL,
    version    INTEGER     NOT NULL,
    body       TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    PRIMARY KEY (domain, version),
    CHECK (domain IN ('KNOWLEDGE', 'PROJECT')),
    CHECK (version >= 1),
    CHECK (body IS NULL OR btrim(body) <> '')
);

-- 실행 이력. agent_id는 처리자로 쓴 에이전트(내장이면 시스템 에이전트)이며 다른 모듈의 값이라 FK가 없다.
-- llm_model_id, model은 실행 시작 시점에 고정한 값이며 외부 에이전트이거나 시작 전에 끝난 실행은 비운다.
-- 쓴 지침 버전은 run_instruction에 남긴다. SKIPPED 사유는 error_message에 둔다.
CREATE TABLE curation.run
(
    id                  UUID PRIMARY KEY     DEFAULT gen_random_uuid(),
    trigger_type        VARCHAR(20) NOT NULL,
    agent_id            UUID,
    llm_model_id        UUID,
    model               VARCHAR(200),
    status              VARCHAR(20) NOT NULL,
    started_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at         TIMESTAMPTZ,
    error_message       TEXT,

    CHECK (trigger_type IN ('SCHEDULE', 'MANUAL')),
    CHECK (status IN ('RUNNING', 'SUCCEEDED', 'FAILED', 'SKIPPED', 'ABORTED')),
    CHECK ((status = 'RUNNING') = (finished_at IS NULL)),
    CHECK (finished_at IS NULL OR finished_at >= started_at)
);

CREATE INDEX idx_run_started ON curation.run (started_at DESC);

-- 실행이 도메인별로 쓴 지침 버전. version이 NULL이면 코드 기본 지침을 쓴 것이다.
CREATE TABLE curation.run_instruction
(
    run_id  UUID        NOT NULL
        REFERENCES curation.run (id) ON DELETE CASCADE,
    domain  VARCHAR(30) NOT NULL,
    version INTEGER,

    PRIMARY KEY (run_id, domain),
    CHECK (domain IN ('KNOWLEDGE', 'PROJECT')),
    CHECK (version IS NULL OR version >= 1)
);

-- 실행에서 처리한 Inbox 항목 하나당 한 행. inbox_id는 다른 모듈의 값이라 FK가 없다.
-- result는 항목 처리 결과의 세부 값이고, 토큰은 모를 때 비운다.
CREATE TABLE curation.run_item
(
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    run_id        UUID        NOT NULL
        REFERENCES curation.run (id) ON DELETE CASCADE,
    inbox_id      UUID        NOT NULL,
    outcome       VARCHAR(20) NOT NULL,
    result        VARCHAR(30),
    error_message TEXT,
    started_at    TIMESTAMPTZ NOT NULL,
    finished_at   TIMESTAMPTZ NOT NULL,
    input_tokens  INTEGER,
    output_tokens INTEGER,

    CHECK (outcome IN ('SUCCEEDED', 'FAILED')),
    CHECK (finished_at >= started_at),
    CHECK (input_tokens IS NULL OR input_tokens >= 0),
    CHECK (output_tokens IS NULL OR output_tokens >= 0)
);

CREATE INDEX idx_run_item_run ON curation.run_item (run_id, started_at);
CREATE INDEX idx_run_item_inbox ON curation.run_item (inbox_id);
