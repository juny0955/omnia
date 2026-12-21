package dev.junyoung.omnia.mcp.internal.memory;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.mcp.internal.CurrentAgent;
import dev.junyoung.omnia.memory.ExperienceView;
import dev.junyoung.omnia.memory.MemoryService;
import dev.junyoung.omnia.memory.MemoryView;
import dev.junyoung.omnia.project.ProjectNotFoundException;
import dev.junyoung.omnia.project.TaskNotFoundException;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class MemoryTools {

	private final MemoryService memory;
	private final MemoryAudienceResolver audiences;

	@McpTool(
		name = "memory_observe",
		description = """
			작업 중 사용자의 선호나 교정, 성공·실패, 예외, 피드백을 경험으로 제출한다.
			제출한 경험은 후보일 뿐이며 관리자가 승인한 규칙만 memory_search와 project_context에 나타난다.
			대화 전문, 비밀번호, 토큰, 개인 정보는 적지 않고 재사용할 수 있는 요약만 적는다.
			프로젝트와 관련 있으면 projectId를, 그 안의 작업이면 taskId도 넣는다. 프로젝트를 쓰려면 project:read 권한이 필요하다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = false,
			destructiveHint = false,
			idempotentHint = false,
			openWorldHint = false))
	@PreAuthorize("hasAuthority('memory:observe')")
	public MemoryObserveResult memoryObserve(
		@McpToolParam(description = "PREFERENCE, CORRECTION, SUCCESS, FAILURE, EXCEPTION, FEEDBACK 중 하나") String type,
		@McpToolParam(description = "경험이 일어난 상황 요약") String context,
		@McpToolParam(description = "관찰한 사실 요약") String observation,
		@McpToolParam(description = "교정이나 피드백의 요지", required = false) String feedback,
		@McpToolParam(description = "관련 프로젝트 id", required = false) String projectId,
		@McpToolParam(description = "projectId 프로젝트에 속한 작업 id", required = false) String taskId) {
		return call(() -> {
			UUID project = uuid("projectId", projectId);
			UUID task = uuid("taskId", taskId);
			var agent = CurrentAgent.get();
			audiences.resolve(agent, project, task);
			return new MemoryObserveResult(memory.observe(new ExperienceView(null,
				type == null ? null : type.toUpperCase(Locale.ROOT), context, observation, feedback, project, task,
				agent.agentId())));
		});
	}

	@McpTool(
		name = "memory_search",
		description = """
			이 에이전트에게 적용되는 승인된 활성 규칙을 조회한다. 후보, 거절, 중지, 철회된 규칙은 나오지 않는다.
			범위가 좁은 순(PROJECT, MACHINE, GLOBAL)으로 정렬해 돌려주며 각 규칙에 scope가 있다. 같은 행동에 대해 규칙이 서로 다르면 범위가 좁은 쪽(PROJECT > MACHINE > GLOBAL)을 따른다.
			프로젝트 규칙을 보려면 projectId를 넣고 project:read 권한이 필요하다. 전역·기기 범위 규칙은 projectId 없이도 조회된다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = true,
			destructiveHint = false,
			idempotentHint = true,
			openWorldHint = false))
	@PreAuthorize("hasAuthority('memory:read')")
	public MemorySearchResult memorySearch(
		@McpToolParam(description = "찾을 내용. 생략하면 적용되는 모든 규칙.", required = false) String query,
		@McpToolParam(description = "프로젝트 id", required = false) String projectId,
		@McpToolParam(description = "projectId 프로젝트에 속한 작업 id", required = false) String taskId) {
		return call(() -> MemorySearchResult.from(search(query, uuid("projectId", projectId), uuid("taskId", taskId))));
	}

	private List<MemoryView> search(String query, UUID projectId, UUID taskId) {
		return memory.search(audiences.resolve(CurrentAgent.get(), projectId, taskId), query);
	}

	private static <T> T call(Supplier<T> action) {
		try {
			return action.get();
		} catch (ProjectNotFoundException e) {
			throw new IllegalArgumentException("프로젝트를 찾을 수 없다. project_list에서 프로젝트 id를 확인한다.");
		} catch (TaskNotFoundException e) {
			throw new IllegalArgumentException("작업을 찾을 수 없거나 해당 프로젝트의 작업이 아니다.");
		}
	}

	private static UUID uuid(String field, String value) {
		if (value == null) {
			return null;
		}
		try {
			UUID id = UUID.fromString(value);
			if (id.toString().equalsIgnoreCase(value)) {
				return id;
			}
		} catch (IllegalArgumentException ignored) {
		}
		throw new IllegalArgumentException(field + "에 올바른 UUID를 넣어야 한다.");
	}
}
