package dev.junyoung.omnia.registry;

import java.util.regex.Pattern;

public final class AssetRules {

	static final int NAME_MAX = 100;
	static final int DESCRIPTION_MAX = 500;
	static final int FILE_CONTENT_MAX = 100_000;
	static final int FILE_COUNT_MAX = 50;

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

	static java.util.List<AssetFile> files(java.util.List<AssetFile> files) {
		if (files == null || files.isEmpty() || files.stream().anyMatch(java.util.Objects::isNull)) {
			throw new IllegalArgumentException("files must not be empty");
		}
		if (files.size() > FILE_COUNT_MAX) {
			throw new IllegalArgumentException("files must contain at most " + FILE_COUNT_MAX + " entries");
		}
		if (files.stream().map(AssetFile::path).distinct().count() != files.size()) {
			throw new IllegalArgumentException("duplicate file path");
		}
		return files.stream().sorted(java.util.Comparator.comparing(AssetFile::path)).toList();
	}
	public static void validateTypeFiles(AssetType type, java.util.List<AssetFile> files) {
		if (type == AssetType.INSTRUCTION && (files.size() != 1 || !files.get(0).path().equals("INSTRUCTION.md")
			|| files.get(0).content().isBlank() || files.get(0).content().contains("<!-- omnia:begin -->")
			|| files.get(0).content().contains("<!-- omnia:end -->"))) {
			throw new IllegalArgumentException("invalid instruction files");
		}
	}

}
