package dev.junyoung.omnia.project.document;

final class DocumentRules {

	static final int TITLE_MAX = 200;

	private DocumentRules() {
	}

	static String title(String title) {
		if (title == null || title.isBlank()) {
			throw new IllegalArgumentException("title must not be blank");
		}
		String trimmed = title.strip();
		if (trimmed.length() > TITLE_MAX) {
			throw new IllegalArgumentException("title must be at most " + TITLE_MAX + " characters");
		}
		return trimmed;
	}
}
