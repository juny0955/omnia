CREATE SCHEMA IF NOT EXISTS registry;

-- 에이전트에 내려주는 설정 자산 (프롬프트, 스킬, 훅 등). 타입은 애플리케이션 enum이 검증한다.
CREATE TABLE registry.asset
(
    id          UUID PRIMARY KEY      DEFAULT gen_random_uuid(),
    type        VARCHAR(30)  NOT NULL,
    name        VARCHAR(100) NOT NULL,
    description TEXT,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),

    UNIQUE (type, name),
    CHECK (btrim(type) <> ''),
    CHECK (btrim(name) <> ''),
    CHECK (updated_at >= created_at)
);

-- 자산 버전 (추가만 하고 수정하지 않는다)
CREATE TABLE registry.asset_version
(
    asset_id   UUID        NOT NULL
        REFERENCES registry.asset (id) ON DELETE CASCADE,
    version    INTEGER     NOT NULL,
    body       TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    PRIMARY KEY (asset_id, version),
    CHECK (version >= 1),
    CHECK (btrim(body) <> '')
);

-- 에이전트별 접근 권한. agent_id는 다른 모듈 테이블이므로 FK를 걸지 않는다.
CREATE TABLE registry.asset_access
(
    agent_id   UUID        NOT NULL,
    asset_id   UUID        NOT NULL
        REFERENCES registry.asset (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    PRIMARY KEY (agent_id, asset_id)
);

-- 자산별 접근 에이전트 조회
CREATE INDEX idx_asset_access_asset ON registry.asset_access (asset_id);
