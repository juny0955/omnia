package dev.junyoung.omnia.mcp.internal.prompt;

import dev.junyoung.omnia.registry.AssetContent;

/** prompt_get 도구의 출력. */
public record PromptResult(String name, int version, String body) {

	static PromptResult from(AssetContent content) {
		return new PromptResult(content.name(), content.version(), content.body());
	}
}
