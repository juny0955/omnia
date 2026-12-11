package dev.junyoung.omnia.knowledge.write;

import java.util.List;
import java.util.Map;

public record CreateDocumentCommand(
	String title,
	String summary,
	String body,
	List<String> tags,
	Map<String, Object> metadata
) {

	public CreateDocumentCommand {
		title = DocumentRules.title(title);
		summary = DocumentRules.summary(summary);
		body = DocumentRules.body(body);
		tags = DocumentRules.tags(tags == null ? List.of() : tags);
		metadata = (metadata == null) ? Map.of() : Map.copyOf(metadata);
	}
}
