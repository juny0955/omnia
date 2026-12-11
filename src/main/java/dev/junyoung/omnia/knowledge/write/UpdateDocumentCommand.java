package dev.junyoung.omnia.knowledge.write;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 문서 수정 요청. null인 필드는 바꾸지 않는다. tagIds와 newTagNames 중 하나라도 주면 두 목록을 합친 집합으로
 * 태그를 통째로 교체하고(합친 결과는 하나 이상이어야 함), newTagNames는 없으면 만들어 연결한다.
 * body를 바꿀 때는 요약이 어긋나지 않도록 summary도 함께 받는다.
 */
public record UpdateDocumentCommand(
	UUID id,
	String title,
	String summary,
	String body,
	List<Integer> tagIds,
	List<String> newTagNames,
	Map<String, Object> metadata
) {

	public UpdateDocumentCommand {
		if (id == null) {
			throw new IllegalArgumentException("id must not be null");
		}
		if (title == null && summary == null && body == null && tagIds == null && newTagNames == null && metadata == null) {
			throw new IllegalArgumentException("at least one field must be provided");
		}
		if (body != null && summary == null) {
			throw new IllegalArgumentException("summary must be provided when body is changed");
		}
		title = (title == null) ? null : DocumentRules.title(title);
		summary = (summary == null) ? null : DocumentRules.summary(summary);
		body = (body == null) ? null : DocumentRules.body(body);
		tagIds = (tagIds == null) ? null : DocumentRules.tagIds(tagIds);
		newTagNames = (newTagNames == null) ? null : DocumentRules.tagNames(newTagNames);
		if (tagIds != null || newTagNames != null) {
			DocumentRules.requireTag(tagIds == null ? List.of() : tagIds, newTagNames == null ? List.of() : newTagNames);
		}
		metadata = (metadata == null) ? null : Map.copyOf(metadata);
	}
}
