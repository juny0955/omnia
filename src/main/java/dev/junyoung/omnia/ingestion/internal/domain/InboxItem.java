package dev.junyoung.omnia.ingestion.internal.domain;

import java.util.Map;
import java.util.UUID;

import dev.junyoung.omnia.ingestion.submission.InboxSubmitCommand;

public record InboxItem(
	String title,
	String content,
	Map<String, Object> metadata,
	UUID submittedBy
) {

	public static InboxItem from(InboxSubmitCommand command) {
		return new InboxItem(
			command.title(),
			command.content(),
			command.metadata(),
			command.submittedBy());
	}
}
