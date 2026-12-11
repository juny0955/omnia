package dev.junyoung.omnia.knowledge.write;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

final class DocumentRules {

	static final int MAX_SUMMARY_LENGTH = 500;
	static final int MAX_BODY_LENGTH = 20_000;

	private DocumentRules() {
	}

	static String title(String title) {
		if (title == null || title.isBlank()) {
			throw new IllegalArgumentException("title must not be blank");
		}
		return title.strip();
	}

	static String summary(String summary) {
		if (summary == null || summary.isBlank()) {
			throw new IllegalArgumentException("summary must not be blank");
		}
		if (summary.length() > MAX_SUMMARY_LENGTH) {
			throw new IllegalArgumentException(
				"summary must be at most " + MAX_SUMMARY_LENGTH + " characters (current " + summary.length() + ")");
		}
		return summary.strip();
	}

	static String body(String body) {
		if (body == null || body.isBlank()) {
			throw new IllegalArgumentException("body must not be blank");
		}
		if (body.length() > MAX_BODY_LENGTH) {
			throw new IllegalArgumentException(
				"body must be at most " + MAX_BODY_LENGTH + " characters (current " + body.length()
					+ "); split it by topic into separate documents");
		}
		return body;
	}

	static List<String> tags(Collection<String> tags) {
		LinkedHashSet<String> normalized = new LinkedHashSet<>();
		for (String tag : tags) {
			if (tag == null || tag.isBlank()) {
				throw new IllegalArgumentException("tag must not be blank");
			}
			normalized.add(tag.strip().toLowerCase());
		}
		return List.copyOf(normalized);
	}
}
