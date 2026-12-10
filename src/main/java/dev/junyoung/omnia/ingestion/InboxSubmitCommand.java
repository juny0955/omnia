package dev.junyoung.omnia.ingestion;

import java.util.Map;
import java.util.UUID;

public record InboxSubmitCommand(
	String title,
	String content,
	String contentType,
	Map<String, Object> metadata,
	UUID submittedBy
) {

	private static final String DEFAULT_CONTENT_TYPE = "TEXT";
	private static final int MAX_CONTENT_TYPE_LENGTH = 50;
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
		contentType = (contentType == null || contentType.isBlank()) ? DEFAULT_CONTENT_TYPE : contentType.strip();
		if (contentType.length() > MAX_CONTENT_TYPE_LENGTH) {
			throw new IllegalArgumentException("contentType must be at most " + MAX_CONTENT_TYPE_LENGTH + " characters");
		}
		metadata = (metadata == null) ? Map.of() : Map.copyOf(metadata);
	}
}
