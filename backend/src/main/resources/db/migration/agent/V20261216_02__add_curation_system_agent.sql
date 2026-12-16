-- 큐레이션 내장 실행의 처리자로 쓰는 시스템 에이전트. id는 코드의 상수와 같아야 한다.
-- 같은 이름의 에이전트가 이미 있으면 id를 덧붙인 이름으로 만들어 마이그레이션이 실패하지 않게 한다.
INSERT INTO agent.agent (id, name, description, type)
SELECT '00000000-0000-4000-8000-000000000001',
       CASE WHEN EXISTS (SELECT 1 FROM agent.agent WHERE name = 'omnia-curator')
                THEN 'omnia-curator-00000000-0000-4000-8000-000000000001'
            ELSE 'omnia-curator' END,
       'Omnia 내장 큐레이션이 Inbox를 정리할 때 쓰는 시스템 에이전트',
       'INTERNAL'
ON CONFLICT (id) DO NOTHING;

INSERT INTO agent.permission (agent_id, permission)
VALUES ('00000000-0000-4000-8000-000000000001', 'curation:process')
ON CONFLICT DO NOTHING;
