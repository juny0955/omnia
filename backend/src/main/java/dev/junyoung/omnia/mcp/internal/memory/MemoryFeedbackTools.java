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
import dev.junyoung.omnia.memory.feedback.FeedbackOutcome;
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
			작업에 적용해 본 메모리의 결과를 Omnia에 보고한다. 에이전트의 보고로 기록되며 사용자의 직접 평가와 구분된다.

			결과(outcome):
			- HELPFUL: 적용했고 도움이 되었다
			- IRRELEVANT: 상황에 맞지 않아 쓸모가 없었다
			- INCORRECT: 내용이 틀렸다
			- OUTDATED: 예전에는 맞았지만 지금은 맞지 않는다
			- CORRECTED: 적용했으나 사용자가 바로잡았다
			- NOT_APPLIED: 보고도 적용하지 않았다

			규칙:
			- version은 메모리를 받았을 때의 버전이다. 그 사이 수정되었어도 받은 버전으로 보고한다.
			- 같은 taskId(없으면 requestId)로 다시 보내도 한 번만 기록되고 duplicate가 true로 돌아온다.
			- reason은 한 줄 200자 이하의 짧은 사유다. 대화 전문, 개인 정보, 인증 정보와 비밀 키는 넣지 않는다.
			- 메모리를 조회만 했거나 보고하지 않은 경우는 성공으로 세지 않는다.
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
		@McpToolParam(description = "결과를 보고할 메모리 id") UUID memoryId,
		@McpToolParam(description = "메모리를 받았을 때의 버전") int version,
		@McpToolParam(description = "HELPFUL, IRRELEVANT, INCORRECT, OUTDATED, CORRECTED, NOT_APPLIED 중 하나") String outcome,
		@McpToolParam(description = "한 줄 200자 이하의 짧은 사유", required = false) String reason,
		@McpToolParam(description = "작업 id. 같은 작업의 재전송을 걸러 낸다", required = false) UUID taskId,
		@McpToolParam(description = "재전송을 걸러 내는 임의 키. taskId가 없을 때 쓴다", required = false) String requestId,
		@McpToolParam(description = "현재 작업의 프로젝트 id", required = false) UUID projectId) {
		var agent = CurrentAgent.get();
		try {
			MemoryAudience audience = audiences.resolve(agent, projectId, taskId);
			return MemoryFeedbackResult.from(feedback.submitByAgent(agent.agentId(), audience,
				new FeedbackCommand(memoryId, version, FeedbackOutcome.parse(outcome), reason, taskId, requestId)));
		} catch (ProjectNotFoundException e) {
			throw new IllegalArgumentException("프로젝트를 찾을 수 없다. project_list에서 프로젝트 id를 확인한다.");
		} catch (TaskNotFoundException e) {
			throw new IllegalArgumentException("작업을 찾을 수 없거나 해당 프로젝트의 작업이 아니다.");
		}
	}
}
