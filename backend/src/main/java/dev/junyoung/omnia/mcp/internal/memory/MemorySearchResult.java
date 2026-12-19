package dev.junyoung.omnia.mcp.internal.memory;

import java.util.List;
import java.util.Map;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import dev.junyoung.omnia.memory.MemoryView;

public record MemorySearchResult(List<Map<String, Object>> memories) {
	private static final JsonMapper JSON = JsonMapper.builder().build();

	// 전역 기억의 scopeKey는 null이므로 MCP 출력 검증에 객체 스키마를 사용한다.
	static MemorySearchResult from(List<MemoryView> views) {
		return new MemorySearchResult(JSON.convertValue(views, new TypeReference<List<Map<String, Object>>>() {}));
	}
}
