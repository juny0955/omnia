package dev.junyoung.omnia.knowledge.write;

import java.util.List;
import java.util.Map;

/** tagIds는 이미 있는 태그, newTagNames는 없으면 만들어 함께 연결할 태그 이름이며 합쳐서 하나 이상이어야 한다. */
public record CreateDocumentCommand(
	String title,
	String summary,
	String body,
	List<Integer> tagIds,
	List<String> newTagNames,
	Map<String, Object> metadata
) {

	public CreateDocumentCommand {
		title = DocumentRules.title(title);
		summary = DocumentRules.summary(summary);
		body = DocumentRules.body(body);
		tagIds = DocumentRules.tagIds(tagIds == null ? List.of() : tagIds);
		newTagNames = DocumentRules.tagNames(newTagNames == null ? List.of() : newTagNames);
		DocumentRules.requireTag(tagIds, newTagNames);
		metadata = (metadata == null) ? Map.of() : Map.copyOf(metadata);
	}
}
