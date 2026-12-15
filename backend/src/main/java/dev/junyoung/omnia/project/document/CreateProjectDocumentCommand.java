package dev.junyoung.omnia.project.document;

import java.util.UUID;

/** agentId는 문서를 반영한 에이전트(Curator)이며, 없으면 사용자가 한 것이다. */
public record CreateProjectDocumentCommand(UUID projectId, String title, String body, DocumentType type,
	UUID agentId) {

	public CreateProjectDocumentCommand {
		if (projectId == null) {
			throw new IllegalArgumentException("projectId must not be null");
		}
		if (type == null) {
			throw new IllegalArgumentException("type must not be null");
		}
		title = DocumentRules.title(title);
		body = body == null ? "" : body;
	}
}
