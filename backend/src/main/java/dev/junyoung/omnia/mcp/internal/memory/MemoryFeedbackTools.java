package dev.junyoung.omnia.mcp.internal.memory;

import java.util.UUID;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.mcp.internal.CurrentAgent;
import dev.junyoung.omnia.memory.MemoryAudience;
import dev.junyoung.omnia.memory.feedback.FeedbackCommand;
import dev.junyoung.omnia.memory.feedback.MemoryFeedback;
import dev.junyoung.omnia.project.ProjectNotFoundException;
import dev.junyoung.omnia.project.TaskNotFoundException;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class MemoryFeedbackTools {

	private final MemoryFeedback feedback;
	private final MemoryAudienceResolver audiences;

	@McpTool(
		name = "memory_feedback",
		description = """
			작업에 적용한 메모리를 Omnia에 보고한다. 조회만 하고 적용하지 않았다면 보고하지 않는다.

			규칙:
			- version은 메모리를 받았을 때의 버전이다. 그 사이 수정되었어도 받은 버전으로 보고한다.
			- 같은 에이전트가 같은 버전을 다시 보내도 한 번만 기록되고 duplicate가 true로 돌아온다.
			- 현재 작업의 projectId(와 그 프로젝트의 taskId)를 알면 함께 보낸다. 프로젝트 범위 메모리는 project:read가 필요하고, 받은 버전이 활성이었고 이 에이전트에 적용되던 메모리만 보고할 수 있다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = false,
			destructiveHint = false,
			idempotentHint = true,
			openWorldHint = false))
	@PreAuthorize("hasAuthority('memory:read') and hasAuthority('memory:observe')")
	public MemoryFeedbackResult memoryFeedback(
		@McpToolParam(description = "적용한 메모리 id") UUID memoryId,
		@McpToolParam(description = "메모리를 받았을 때의 버전") int version,
		@McpToolParam(description = "작업 id. 프로젝트 범위를 확인하는 데 쓴다", required = false) UUID taskId,
		@McpToolParam(description = "현재 작업의 프로젝트 id", required = false) UUID projectId) {
		var agent = CurrentAgent.get();
		try {
			MemoryAudience audience = audiences.resolve(agent, projectId, taskId);
			return MemoryFeedbackResult.from(feedback.submitByAgent(agent.agentId(), audience,
				new FeedbackCommand(memoryId, version)));
		} catch (ProjectNotFoundException e) {
			throw new IllegalArgumentException("프로젝트를 찾을 수 없다. project_list에서 프로젝트 id를 확인한다.");
		} catch (TaskNotFoundException e) {
			throw new IllegalArgumentException("작업을 찾을 수 없거나 해당 프로젝트의 작업이 아니다.");
		}
	}
}
