package dev.junyoung.omnia.registry;

import java.util.regex.Pattern;

final class AssetRules {

	static final int NAME_MAX = 100;
	static final int DESCRIPTION_MAX = 500;
	static final int BODY_MAX = 50_000;

	private static final Pattern NAME = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

	private AssetRules() {
	}

	static AssetType type(AssetType type) {
		if (type == null) {
			throw new IllegalArgumentException("type must not be null");
		}
		return type;
	}

	/** 소문자·숫자·하이픈만 허용한다. */
	static String name(String name) {
		if (name == null || name.length() > NAME_MAX || !NAME.matcher(name).matches()) {
			throw new IllegalArgumentException("name must be lowercase letters, digits and hyphens, up to " + NAME_MAX + " characters");
		}
		return name;
	}

	/** 공백뿐이면 없는 것으로 본다. */
	static String description(String description) {
		if (description == null || description.isBlank()) {
			return null;
		}
		String trimmed = description.strip();
		if (trimmed.length() > DESCRIPTION_MAX) {
			throw new IllegalArgumentException("description must be at most " + DESCRIPTION_MAX + " characters");
		}
		return trimmed;
	}

	static String body(String body) {
		if (body == null || body.isBlank()) {
			throw new IllegalArgumentException("body must not be blank");
		}
		if (body.length() > BODY_MAX) {
			throw new IllegalArgumentException("body must be at most " + BODY_MAX + " characters");
		}
		return body;
	}
}
