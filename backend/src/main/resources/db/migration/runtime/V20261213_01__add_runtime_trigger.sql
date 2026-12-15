-- 실행 트리거. 종류별 설정은 하위 테이블에 둔다. 현재는 스케줄만 있고 웹훅·이벤트는 필요할 때 테이블과 type 값을 추가한다.
-- 종류별 행은 같은 트랜잭션에서 trigger와 함께 만들어야 한다.
CREATE TABLE runtime.trigger
(
    id         UUID PRIMARY KEY     DEFAULT gen_random_uuid(),
    profile_id UUID        NOT NULL
        REFERENCES runtime.profile (id) ON DELETE CASCADE,
    type       VARCHAR(30) NOT NULL,
    enabled    BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CHECK (type IN ('SCHEDULE', 'WEBHOOK', 'EVENT')),
    CHECK (updated_at >= created_at)
);

CREATE INDEX idx_trigger_profile
    ON runtime.trigger (profile_id);

-- 크론식은 Spring CronExpression(6필드) 형식이며 값 검증은 애플리케이션에서 한다.
CREATE TABLE runtime.schedule
(
    trigger_id UUID PRIMARY KEY
        REFERENCES runtime.trigger (id) ON DELETE CASCADE,
    cron       VARCHAR(100) NOT NULL,
    zone       VARCHAR(50)  NOT NULL DEFAULT 'Asia/Seoul',

    CHECK (btrim(cron) <> ''),
    CHECK (btrim(zone) <> '')
);

-- 스케줄은 이제 trigger·schedule로 표현한다.
ALTER TABLE runtime.profile DROP COLUMN interval_seconds;

-- 어떤 트리거로 실행됐는지 남긴다. 수동 실행은 NULL이며, 트리거가 삭제돼도 이력이 남도록 FK를 걸지 않는다.
ALTER TABLE runtime.run ADD COLUMN trigger_id UUID;
CREATE INDEX idx_run_trigger_started ON runtime.run (trigger_id, started_at DESC) WHERE trigger_id IS NOT NULL;
