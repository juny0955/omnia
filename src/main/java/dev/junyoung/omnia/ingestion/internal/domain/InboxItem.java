package dev.junyoung.omnia.ingestion.internal.domain;

import java.util.Map;
import java.util.UUID;

import dev.junyoung.omnia.ingestion.InboxSubmitCommand;

public record InboxItem(
	String title,
	String content,
	String contentType,
	Map<String, Object> metadata,
	UUID submittedBy
) {

	public static InboxItem from(InboxSubmitCommand command) {
		return new InboxItem(
			command.title(),
			command.content(),
			command.contentType(),
			command.metadata(),
			command.submittedBy());
	}
}
