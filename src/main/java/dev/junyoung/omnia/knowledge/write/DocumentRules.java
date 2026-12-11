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

	static void requireTag(Collection<Integer> tagIds, Collection<String> newTagNames) {
		if (tagIds.isEmpty() && newTagNames.isEmpty()) {
			throw new IllegalArgumentException("at least one tag is required");
		}
	}

	static List<String> tagNames(Collection<String> names) {
		LinkedHashSet<String> normalized = new LinkedHashSet<>();
		for (String name : names) {
			if (name == null || name.isBlank()) {
				throw new IllegalArgumentException("tag name must not be blank");
			}
			normalized.add(name.strip().toLowerCase());
		}
		return List.copyOf(normalized);
	}

	static List<Integer> tagIds(Collection<Integer> tagIds) {
		LinkedHashSet<Integer> distinct = new LinkedHashSet<>();
		for (Integer tagId : tagIds) {
			if (tagId == null) {
				throw new IllegalArgumentException("tagId must not be null");
			}
			distinct.add(tagId);
		}
		return List.copyOf(distinct);
	}
}
