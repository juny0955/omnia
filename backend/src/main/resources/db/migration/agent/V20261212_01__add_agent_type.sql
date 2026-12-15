-- 내부 에이전트는 Omnia 안에서 실행되고 토큰 없이 신원·권한만 갖는다. 기존 에이전트는 모두 외부이다.
ALTER TABLE agent.agent
    ADD COLUMN type VARCHAR(20) NOT NULL DEFAULT 'EXTERNAL',
    ADD CONSTRAINT agent_type_valid CHECK (type IN ('INTERNAL', 'EXTERNAL'));
