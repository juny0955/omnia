package dev.junyoung.omnia.mcp.internal.prompt;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.mcp.internal.CurrentAgent;
import dev.junyoung.omnia.registry.AssetNotFoundException;
import dev.junyoung.omnia.registry.AssetReader;
import dev.junyoung.omnia.registry.AssetType;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class PromptTools {

	private final AssetReader assetReader;

	@McpTool(
		name = "prompt_list",
		description = """
			이 에이전트가 읽을 수 있도록 허용된 프롬프트의 이름, 설명, 최신 버전 번호를 이름순으로 돌려준다.
			허용된 프롬프트가 없으면 빈 목록이다.
			본문은 포함하지 않으며, 읽으려면 prompt_get에 이름을 넣어 호출한다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = true,
			destructiveHint = false,
			idempotentHint = true,
			openWorldHint = false))
	public PromptListResult promptList() {
		return new PromptListResult(assetReader.list(CurrentAgent.get().agentId(), AssetType.PROMPT).stream()
			.map(PromptInfo::from)
			.toList());
	}

	@McpTool(
		name = "prompt_get",
		description = """
			프롬프트의 최신 버전 본문을 읽는다. prompt_list가 돌려준 이름을 쓴다.

			- 본문(body)은 이 에이전트가 따라야 할 지침이다.
			- version은 프롬프트가 새로 게시될 때마다 오르는 번호이다.
			- 없는 이름이거나 이 에이전트에 허용되지 않은 프롬프트는 같은 오류로 응답한다.
			""",
		generateOutputSchema = true,
		annotations = @McpAnnotations(
			readOnlyHint = true,
			destructiveHint = false,
			idempotentHint = true,
			openWorldHint = false))
	public PromptResult promptGet(
		@McpToolParam(description = "prompt_list가 돌려준 프롬프트 이름") String name) {
		try {
			return PromptResult.from(assetReader.get(CurrentAgent.get().agentId(), AssetType.PROMPT, name));
		} catch (AssetNotFoundException e) {
			throw new IllegalArgumentException("프롬프트를 찾을 수 없다: " + name);
		}
	}
}
