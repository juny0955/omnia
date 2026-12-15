CREATE SCHEMA IF NOT EXISTS decision;

-- 판단 호출 이력. 호출 하나당 한 행이다.
-- agent_id는 다른 모듈의 값이므로 FK를 걸지 않으며, NULL이면 에이전트 없이 호출한 것이다.
-- 입력 원문은 저장하지 않는다.
-- model은 응답에 온 모델 이름이라 호출이 실패했거나 응답을 받기 전에 끝났으면 비운다.
-- answer는 판단 유형별 결과(확률 포함)이며 성공했을 때만 채운다.
CREATE TABLE decision.history
(
    id            UUID PRIMARY KEY      DEFAULT gen_random_uuid(),
    purpose       VARCHAR(100) NOT NULL,
    agent_id      UUID,
    model         VARCHAR(200),
    status        VARCHAR(20)  NOT NULL,
    answer        JSONB,
    error_message TEXT,
    input_tokens  INTEGER,
    output_tokens INTEGER,
    duration_ms   INTEGER      NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CHECK (btrim(purpose) <> ''),
    CHECK (status IN ('SUCCEEDED', 'FAILED')),
    CHECK ((status = 'SUCCEEDED') = (answer IS NOT NULL)),
    CHECK ((status = 'FAILED') = (error_message IS NOT NULL)),
    CHECK (input_tokens IS NULL OR input_tokens >= 0),
    CHECK (output_tokens IS NULL OR output_tokens >= 0),
    CHECK (duration_ms >= 0)
);

CREATE INDEX idx_history_purpose_created ON decision.history (purpose, created_at DESC);
CREATE INDEX idx_history_agent_created
    ON decision.history (agent_id, created_at DESC) WHERE agent_id IS NOT NULL;
CREATE INDEX idx_history_created ON decision.history (created_at DESC);
