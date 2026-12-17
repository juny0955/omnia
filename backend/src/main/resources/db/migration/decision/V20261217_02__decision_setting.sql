-- 판단 설정은 전체에 하나뿐이다. NULL은 DB 재정의가 없어 기존 설정을 따른다는 뜻이다.
CREATE TABLE decision.setting
(
    id                    BOOLEAN PRIMARY KEY DEFAULT TRUE,
    jev_api_key           BYTEA,
    jev_model             VARCHAR(100),
    jev_timeout_seconds   INTEGER,
    tool_calls_per_minute INTEGER,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT now(),

    CHECK (id),
    CHECK (jev_api_key IS NULL OR octet_length(jev_api_key) > 0),
    CHECK (jev_model IS NULL OR btrim(jev_model) <> ''),
    CHECK (jev_timeout_seconds IS NULL OR jev_timeout_seconds > 0),
    CHECK (tool_calls_per_minute IS NULL OR tool_calls_per_minute > 0),
    CHECK (updated_at >= created_at)
);

INSERT INTO decision.setting (id) VALUES (TRUE);
