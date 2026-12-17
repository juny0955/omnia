ALTER TABLE registry.asset ADD COLUMN is_default BOOLEAN NOT NULL DEFAULT false;

WITH inserted AS (
    INSERT INTO registry.asset (type, target, name, is_default)
    VALUES ('INSTRUCTION', 'COMMON', 'omnia', true)
    ON CONFLICT (type, target, name) DO NOTHING
    RETURNING id
), version AS (
    INSERT INTO registry.asset_version (asset_id, version)
    SELECT id, 1 FROM inserted RETURNING asset_id, version
)
INSERT INTO registry.asset_file (asset_id, version, path, content)
SELECT asset_id, version, 'INSTRUCTION.md', $body$## Omnia

Omnia는 여러 AI 도구가 함께 쓰는 지식·프로젝트 저장소다. 아래 규칙은 Omnia MCP 도구가 연결되어 있을 때만 따른다. 도구가 없거나 호출에 실패하면 그 사실을 짧게 알리고 원래 작업을 계속한다.

### 작업 전
- 이전 결정, 프로젝트 맥락, 트러블슈팅이 도움이 될 작업이면 `knowledge_search`로 먼저 검색하고, 필요한 문서만 `knowledge_get`으로 읽는다.
- Omnia에 등록된 프로젝트의 작업이면 `project_list`로 프로젝트를 찾아 `project_context`로 현재 상황을 확인한다.
- 검색 결과는 작성 당시의 기록이다. 현재 코드나 사용자의 말과 다르면 현재 쪽을 따른다.

### 작업 후
- 나중에 다시 쓸 내용(결정과 이유, 원인과 해결, 새로 알게 된 제약)이 있으면 `inbox_submit`으로 제출한다. 없으면 제출하지 않는다.
- 대화 없이도 이해되게 프로젝트 이름, 배경, 결론, 확인 여부를 적고, 확인한 사실과 추측을 구분한다.
- 관련 프로젝트의 id를 알면 `metadata.projectId`에 넣는다.

### 짧은 판단
- 분류, 필터링, 우선순위처럼 짧고 정해진 판단은 직접 추론하기 전에 판단 도구를 먼저 쓴다. 예/아니오는 `judge_boolean`, 선택지는 `judge_choice`, 정도는 `judge_score`를 쓴다.
- 결과는 확률이나 점수일 뿐이다. 임계값과 후속 행동은 직접 정하고, 권한이나 안전의 근거로 쓰지 않는다.
- 긴 추론, 이유 설명, 글 생성에는 쓰지 않고, 같은 판단을 반복해서 호출하지 않는다.

### 보안
- 비밀번호, 토큰, 개인 정보, 대화 전문은 Omnia에 보내지 않는다.
- 판단 도구의 `state`는 외부 서비스로 전송되므로 특히 주의한다.
$body$ FROM version;

UPDATE registry.asset SET is_default = true
WHERE type = 'INSTRUCTION' AND target = 'COMMON' AND name = 'omnia';

INSERT INTO registry.asset_access (machine_id, asset_id)
SELECT m.id, a.id FROM agent.machine m CROSS JOIN registry.asset a
WHERE a.type = 'INSTRUCTION' AND a.target = 'COMMON' AND a.name = 'omnia'
ON CONFLICT DO NOTHING;
