package dev.junyoung.omnia.registry;

public record AssetFile(String path, String content) {

	public AssetFile {
		if (path == null || path.isBlank() || path.startsWith("/") || path.indexOf('\0') >= 0 || path.contains("\\")
			|| path.matches("^[A-Za-z]:.*") || java.util.Arrays.stream(path.split("/", -1))
				.anyMatch(part -> part.isEmpty() || part.equals(".") || part.equals(".."))) {
			throw new IllegalArgumentException("invalid relative file path");
		}
		if (content == null) {
			throw new IllegalArgumentException("file content must not be null");
		}
		if (content.codePointCount(0, content.length()) > AssetRules.FILE_CONTENT_MAX) {
			throw new IllegalArgumentException("file content must be at most " + AssetRules.FILE_CONTENT_MAX + " characters");
		}
	}
}
