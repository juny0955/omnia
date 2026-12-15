package dev.junyoung.omnia.ingestion.submission;

import java.util.Map;
import java.util.UUID;

public record InboxSubmitCommand(
	String title,
	String content,
	Map<String, Object> metadata,
	UUID submittedBy
) {

	private static final int MAX_CONTENT_LENGTH = 100_000;

	public InboxSubmitCommand {
		if (content == null || content.isBlank()) {
			throw new IllegalArgumentException("content must not be blank");
		}
		if (content.length() > MAX_CONTENT_LENGTH) {
			throw new IllegalArgumentException("content must be at most " + MAX_CONTENT_LENGTH + " characters");
		}
		if (submittedBy == null) {
			throw new IllegalArgumentException("submittedBy must not be null");
		}
		metadata = (metadata == null) ? Map.of() : Map.copyOf(metadata);
	}
}
