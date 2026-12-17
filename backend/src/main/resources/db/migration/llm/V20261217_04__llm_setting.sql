-- LLM 호출 설정은 전체에 하나뿐이다. NULL이면 DB 재정의 없이 기존 설정을 따른다.
CREATE TABLE llm.setting
(
    id              BOOLEAN PRIMARY KEY DEFAULT TRUE,
    timeout_seconds INTEGER,
    max_retries     INTEGER,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),

    CHECK (id),
    CHECK (timeout_seconds IS NULL OR timeout_seconds > 0),
    CHECK (max_retries IS NULL OR max_retries >= 0),
    CHECK (updated_at >= created_at)
);

INSERT INTO llm.setting (id) VALUES (TRUE);
