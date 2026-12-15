package dev.junyoung.omnia.project.document;

import java.util.UUID;

/** null인 필드는 바꾸지 않는다. expectedVersion은 호출자가 읽은 시점의 version이다. */
public record UpdateProjectDocumentCommand(UUID id, int expectedVersion, String title, String body,
	DocumentType type, UUID agentId) {

	public UpdateProjectDocumentCommand {
		if (id == null) {
			throw new IllegalArgumentException("id must not be null");
		}
		if (title == null && body == null && type == null) {
			throw new IllegalArgumentException("at least one field must be provided");
		}
		title = title == null ? null : DocumentRules.title(title);
	}
}
