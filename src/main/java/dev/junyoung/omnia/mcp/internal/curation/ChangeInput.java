package dev.junyoung.omnia.mcp.internal.curation;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonInclude;

import dev.junyoung.omnia.knowledge.LinkRelation;

/**
 * inbox_complete의 변경 하나. type에 따라 쓰는 필드가 다르다.
 * CREATE: ref(선택), title, summary, body, tagIds/newTagNames.
 * UPDATE: id와 바꿀 필드.
 * LINK: from(fromId 또는 fromRef), to(toId 또는 toRef), relation. 양 끝은 id와 ref 중 하나만 준다.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ChangeInput(
	ChangeType type,
	@Nullable String ref,
	@Nullable UUID id,
	@Nullable String title,
	@Nullable String summary,
	@Nullable String body,
	@Nullable List<Integer> tagIds,
	@Nullable List<String> newTagNames,
	@Nullable Map<String, Object> metadata,
	@Nullable UUID fromId,
	@Nullable String fromRef,
	@Nullable UUID toId,
	@Nullable String toRef,
	@Nullable LinkRelation relation
) {
}
