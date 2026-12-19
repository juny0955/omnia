WITH eligible AS (
    SELECT a.id, v.version + 1 AS version
    FROM registry.asset a
    JOIN registry.asset_version v ON v.asset_id = a.id
    JOIN registry.asset_file f ON f.asset_id = v.asset_id AND f.version = v.version
    WHERE a.type = 'INSTRUCTION' AND a.target = 'COMMON' AND a.name = 'omnia'
      AND v.version = (SELECT max(version) FROM registry.asset_version WHERE asset_id = a.id)
      AND f.path = 'INSTRUCTION.md' AND f.content = $original$## Omnia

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
$original$
      AND (SELECT count(*) FROM registry.asset_file WHERE asset_id = a.id AND version = v.version) = 1
), inserted AS (
    INSERT INTO registry.asset_version (asset_id, version)
    SELECT id, version FROM eligible
    RETURNING asset_id, version
), files AS (
    INSERT INTO registry.asset_file (asset_id, version, path, content)
    SELECT asset_id, version, 'INSTRUCTION.md', $updated$## Omnia

Omnia는 여러 AI 도구가 함께 쓰는 지식·프로젝트 저장소다. 아래 규칙은 Omnia MCP 도구가 연결되어 있을 때만 따른다. 도구가 없거나 호출에 실패하면 그 사실을 짧게 알리고 원래 작업을 계속한다.

### 작업 전
- 이전 결정, 프로젝트 맥락, 트러블슈팅이 도움이 될 작업이면 `knowledge_search`로 먼저 검색하고, 필요한 문서만 `knowledge_get`으로 읽는다.
- Omnia에 등록된 프로젝트의 작업이면 `project_list`로 프로젝트를 찾아 `project_context`로 현재 상황을 확인한다.
- 검색 결과는 작성 당시의 기록이다. 현재 코드나 사용자의 말과 다르면 현재 쪽을 따른다.

- 작업을 시작할 때 적용할 규칙을 확인한다. `project_context`를 호출했으면 결과의 `memories`를 따르고, 등록된 프로젝트가 아니면 `memory_search`를 호출한다. 사용자의 현재 지시가 규칙보다 우선한다.

### 작업 후
- 나중에 다시 쓸 내용(결정과 이유, 원인과 해결, 새로 알게 된 제약)이 있으면 `inbox_submit`으로 제출한다. 없으면 제출하지 않는다.
- 대화 없이도 이해되게 프로젝트 이름, 배경, 결론, 확인 여부를 적고, 확인한 사실과 추측을 구분한다.
- 관련 프로젝트의 id를 알면 `metadata.projectId`에 넣는다.

### 메모리
- 사용자가 일하는 방식을 교정하거나 앞으로도 지킬 선호를 밝히면 `memory_observe`로 제출한다. 이번 작업에만 해당하는 지시와 에이전트의 추측은 제출하지 않는다.
- 계속 지키라고 직접 말한 것은 `PREFERENCE`, 그 밖의 교정은 `CORRECTION`으로 제출한다. 상황, 지킬 내용, 이유를 대화 없이도 이해되게 요약한다.
- 한 프로젝트에만 해당하면 `projectId`를, 등록된 작업 중이면 `taskId`도 넣는다. 모든 프로젝트에 해당하면 둘 다 넣지 않는다.
- 이미 있는 규칙과 같은 내용은 다시 제출하지 않는다.
- 규칙을 실제로 적용했거나 규칙이 틀렸으면, 작업을 마칠 때 `memory_feedback`으로 결과를 남긴다. 조회만 한 규칙에는 남기지 않는다.
- 제출한 내용은 사용자가 승인해야 규칙이 된다. 승인 전에는 규칙으로 취급하지 않는다.
- 새 제안이 있으면 작업을 마칠 때 건수만 한 번 알린다.
- 지식, 설계 결정, 문제 해결 기록은 메모리가 아니라 `inbox_submit`으로 제출한다.

### 짧은 판단
- 분류, 필터링, 우선순위처럼 짧고 정해진 판단은 직접 추론하기 전에 판단 도구를 먼저 쓴다. 예/아니오는 `judge_boolean`, 선택지는 `judge_choice`, 정도는 `judge_score`를 쓴다.
- 결과는 확률이나 점수일 뿐이다. 임계값과 후속 행동은 직접 정하고, 권한이나 안전의 근거로 쓰지 않는다.
- 긴 추론, 이유 설명, 글 생성에는 쓰지 않고, 같은 판단을 반복해서 호출하지 않는다.

### 보안
- 비밀번호, 토큰, 개인 정보, 대화 전문은 Omnia에 보내지 않는다.
- 판단 도구의 `state`는 외부 서비스로 전송되므로 특히 주의한다.
$updated$ FROM inserted
    RETURNING asset_id
)
UPDATE registry.asset SET updated_at = now()
WHERE id IN (SELECT asset_id FROM files);
