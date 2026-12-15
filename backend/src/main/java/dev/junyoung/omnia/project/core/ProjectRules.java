package dev.junyoung.omnia.project.core;

final class ProjectRules {

	static final int NAME_MAX = 100;

	private ProjectRules() {
	}

	static String name(String name) {
		if (name == null || name.isBlank()) {
			throw new IllegalArgumentException("name must not be blank");
		}
		String trimmed = name.strip();
		if (trimmed.length() > NAME_MAX) {
			throw new IllegalArgumentException("name must be at most " + NAME_MAX + " characters");
		}
		return trimmed;
	}

	static String repositoryUrl(String url) {
		return url == null || url.isBlank() ? null : url.strip();
	}
}
