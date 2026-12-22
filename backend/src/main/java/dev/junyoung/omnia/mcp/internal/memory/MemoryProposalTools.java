package dev.junyoung.omnia.mcp.internal.memory;

import java.util.Map;
import java.util.UUID;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.mcp.internal.CurrentAgent;
import lombok.RequiredArgsConstructor;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
public class MemoryProposalTools {

	private static final String AUTH = "hasAuthority('memory:read') and hasAuthority('memory:review') and hasAuthority('project:read')";

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final TypeReference<Map<String, Object>> OUTPUT = new TypeReference<>() {
	};

	private final MemoryProposals proposals;

	@McpTool(
		name = "memory_proposal_list",
		description = """
			이 프로젝트에서 볼 수 있는 검토 대기 메모리 제안을 돌려준다. 신규 후보(CREATE)와 유지보수(EDIT, SUSPEND, RESUME, ARCHIVE) 제안이 보인다. 범위를 바꾸는 EDIT는 원본 범위와 새 범위를 모두 볼 수 있을 때만 보이고, 한쪽이라도 이 프로젝트에서 볼 수 없는 제안은 보이지 않는다.
			사용자가 목록을 요청했을 때 호출한다. 작업 시작 때는 project_context의 중요한 충돌만, 작업 중에는 알리지 않고, 완료할 때 새 건수만 안내한다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
			openWorldHint = false))
	@PreAuthorize(AUTH)
	public Map<String, Object> memoryProposalList(
		@McpToolParam(description = "project_list가 돌려준 프로젝트 id") String projectId) {
		return output(proposals.list(CurrentAgent.get(), uuid("projectId", projectId)));
	}

	@McpTool(
		name = "memory_proposal_get",
		description = """
			메모리 제안 하나의 본문, 사유, 대상 규칙(memoryId, baseVersion), 변경 전 내용, 처리 이력과 이 프로젝트의 근거 경험을 읽는다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
			openWorldHint = false))
	@PreAuthorize(AUTH)
	public Map<String, Object> memoryProposalGet(
		@McpToolParam(description = "프로젝트 id") String projectId,
		@McpToolParam(description = "memory_proposal_list가 돌려준 제안 id") String id) {
		return output(proposals.get(CurrentAgent.get(), uuid("projectId", projectId), uuid("id", id)));
	}

	@McpTool(
		name = "memory_proposal_revise",
		description = """
			신규 후보(CREATE) 제안의 제목과 본문을 고친 수정안으로 바꾼다. 범위는 바꿀 수 없다.
			memory_proposal_get으로 읽은 최신 version을 넣는다. 충돌하면 다시 조회한 뒤 재시도한다.
			수정한 제안은 다시 검토 대기가 된다. 확정은 관리자가 한다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(readOnlyHint = false, destructiveHint = true, idempotentHint = false,
			openWorldHint = false))
	@PreAuthorize(AUTH)
	public Map<String, Object> memoryProposalRevise(
		@McpToolParam(description = "프로젝트 id") String projectId,
		@McpToolParam(description = "제안 id") String id,
		@McpToolParam(description = "memory_proposal_get으로 확인한 최신 version") Integer version,
		@McpToolParam(description = "새 제목") String title,
		@McpToolParam(description = "새 본문. 대화 전문이나 비밀값은 적지 않는다.") String content) {
		return output(proposals.revise(CurrentAgent.get(), uuid("projectId", projectId), uuid("id", id),
			version(version), title, content));
	}

	@McpTool(
		name = "memory_proposal_review",
		description = """
			제안에 대한 사용자의 승인(APPROVE) 또는 거절(REJECT) 의사를 확인한다. 이 도구는 의사를 저장하지 않고 제안을 확정하지도 않는다.
			사용자 확인을 검증할 수 없으므로 결과의 reviewUrl(관리자 대시보드 상대 경로)을 사용자에게 알려 직접 처리하게 한다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true,
			openWorldHint = false))
	@PreAuthorize(AUTH)
	public Map<String, Object> memoryProposalReview(
		@McpToolParam(description = "프로젝트 id") String projectId,
		@McpToolParam(description = "제안 id") String id,
		@McpToolParam(description = "memory_proposal_get으로 확인한 최신 version") Integer version,
		@McpToolParam(description = "APPROVE 또는 REJECT") String action) {
		return output(proposals.intent(CurrentAgent.get(), uuid("projectId", projectId), uuid("id", id),
			version(version), action));
	}

	// 타입 있는 출력은 null 필드(before, scopeKey 등)를 검증에서 거부하므로 객체 스키마로 돌려준다.
	private static Map<String, Object> output(Object result) {
		return JSON.convertValue(result, OUTPUT);
	}

	private static int version(Integer version) {
		if (version == null || version < 1) {
			throw new IllegalArgumentException("version은 1 이상의 정수여야 한다.");
		}
		return version;
	}

	private static UUID uuid(String field, String value) {
		try {
			UUID id = UUID.fromString(value);
			if (id.toString().equalsIgnoreCase(value)) {
				return id;
			}
		} catch (IllegalArgumentException | NullPointerException ignored) {
		}
		throw new IllegalArgumentException(field + "에 올바른 UUID를 넣어야 한다.");
	}
}
