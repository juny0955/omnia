-- 분석기가 이미 검토한 입력(학습 발견, 기억 버전별 부정 피드백). 같은 입력으로 LLM 호출과 제안이 되풀이되지 않게 한다.
CREATE TABLE memory.maintenance_analysis
(
    input_key      TEXT PRIMARY KEY,
    memory_id      UUID        NOT NULL REFERENCES memory.memory (id),
    memory_version INTEGER     NOT NULL,
    proposal_id    UUID REFERENCES memory.proposal (id),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
