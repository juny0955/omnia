package dev.junyoung.omnia.knowledge.write;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 문서 수정 요청. null인 필드는 바꾸지 않는다. tags는 빈 목록이면 모두 지우고 값이 있으면 통째로 교체하며,
 * body를 바꿀 때는 요약이 어긋나지 않도록 summary도 함께 받는다.
 */
public record UpdateDocumentCommand(
	UUID id,
	String title,
	String summary,
	String body,
	List<String> tags,
	Map<String, Object> metadata
) {

	public UpdateDocumentCommand {
		if (id == null) {
			throw new IllegalArgumentException("id must not be null");
		}
		if (title == null && summary == null && body == null && tags == null && metadata == null) {
			throw new IllegalArgumentException("at least one field must be provided");
		}
		if (body != null && summary == null) {
			throw new IllegalArgumentException("summary must be provided when body is changed");
		}
		title = (title == null) ? null : DocumentRules.title(title);
		summary = (summary == null) ? null : DocumentRules.summary(summary);
		body = (body == null) ? null : DocumentRules.body(body);
		tags = (tags == null) ? null : DocumentRules.tags(tags);
		metadata = (metadata == null) ? null : Map.copyOf(metadata);
	}
}
