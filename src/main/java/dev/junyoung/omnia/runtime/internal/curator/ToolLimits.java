package dev.junyoung.omnia.runtime.internal.curator;

/** 항목 하나를 처리하는 동안 LLM이 읽기 도구로 가져갈 수 있는 양의 상한. */
public record ToolLimits(int maxCalls, int maxSearchResults, int maxBodyChars, int maxLinks, int maxTags) {

	public static ToolLimits defaults() {
		return new ToolLimits(20, 20, 20_000, 50, 200);
	}
}
