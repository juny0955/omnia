package dev.junyoung.omnia.registry;

import java.util.regex.Pattern;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public final class AssetRules {

	static final int NAME_MAX = 100;
	static final int DESCRIPTION_MAX = 500;
	static final int FILE_CONTENT_MAX = 100_000;
	static final int FILE_COUNT_MAX = 50;

	private static final java.util.Set<String> CODEX_EVENTS = java.util.Set.of(
		"PreToolUse", "PermissionRequest", "PostToolUse", "PreCompact", "PostCompact", "SessionStart", "SessionEnd",
		"UserPromptSubmit", "SubagentStart", "SubagentStop", "Stop", "Interrupt", "PreModelRequest", "PostModelRequest");
	private static final java.util.Set<String> COMMON_EVENTS = java.util.Set.of(
		"SessionStart", "SessionEnd", "UserPromptSubmit", "PreToolUse", "PostToolUse", "PermissionRequest",
		"SubagentStart", "SubagentStop", "PreCompact", "PostCompact", "Stop", "Interrupt");
	private static final java.util.Set<String> COMMON_GROUP_KEYS = java.util.Set.of("matcher", "hooks");
	private static final java.util.Set<String> COMMON_HANDLER_KEYS = java.util.Set.of("type", "command", "timeout", "statusMessage", "async");
	private static final Pattern NAME = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");
	private static final JsonMapper JSON = JsonMapper.builder()
		.enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();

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
	public static void validateTypeFiles(AssetType type, AssetTarget target, java.util.List<AssetFile> files) {
		if (type == AssetType.INSTRUCTION && (files.size() != 1 || !files.get(0).path().equals("INSTRUCTION.md")
			|| files.get(0).content().isBlank() || files.get(0).content().contains("<!-- omnia:begin -->")
			|| files.get(0).content().contains("<!-- omnia:end -->"))) {
			throw new IllegalArgumentException("invalid instruction files");
		}
		if (type == AssetType.HOOK) {
			validateHookFiles(target, files);
		}
		if (type == AssetType.PLUGIN) {
			validatePluginFiles(files);
		}
	}

	private static void validatePluginFiles(java.util.List<AssetFile> files) {
		if (files.size() != 1 || !files.get(0).path().equals("plugin.json")) throw invalidPlugin("plugin.json");
		JsonNode root;
		try {
			root = JSON.readTree(files.get(0).content());
		} catch (JacksonException e) {
			throw new IllegalArgumentException("invalid plugin: plugin.json", e);
		}
		if (root == null || !root.isObject()) throw invalidPlugin("plugin.json");
		for (var field : root.properties()) {
			if (!java.util.Set.of("marketplace", "plugin").contains(field.getKey())) throw invalidPlugin(field.getKey());
		}
		JsonNode marketplace = root.get("marketplace");
		if (marketplace == null || !marketplace.isObject()) throw invalidPlugin("marketplace");
		String name = pluginString(marketplace, "name", "marketplace.name");
		String source = pluginString(marketplace, "source", "marketplace.source");
		String plugin = pluginString(root, "plugin", "plugin");
		if (name.contains("@")) throw invalidPlugin("marketplace.name");
		if (plugin.contains("@")) throw invalidPlugin("plugin");
		if (!source.matches("(?:[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+|https://[^/#]+/[^#]+|ssh://[^/#]+/[^#]+|git@[^:]+:[^#]+)(?:#[^#]+)?")
			|| source.startsWith("./") || source.startsWith("../")) throw invalidPlugin("marketplace.source");
	}

	private static String pluginString(JsonNode node, String field, String path) {
		JsonNode value = node.get(field);
		if (value == null || !value.isString() || value.asString().isEmpty()
			|| value.asString().codePoints().anyMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c) || Character.isISOControl(c))) {
			throw invalidPlugin(path);
		}
		return value.asString();
	}

	private static IllegalArgumentException invalidPlugin(String path) {
		return new IllegalArgumentException("invalid plugin: " + path);
	}

	private static void validateHookFiles(AssetTarget target, java.util.List<AssetFile> files) {
		AssetFile config = files.stream().filter(file -> file.path().equals("hooks.json")).findFirst()
			.orElseThrow(() -> new IllegalArgumentException("invalid hook: hooks.json missing"));
		for (AssetFile file : files) {
			if (file.path().contains("/") || file.path().contains("\\")) {
				throw new IllegalArgumentException("invalid hook: " + file.path());
			}
		}
		JsonNode root;
		try {
			root = JSON.readTree(config.content());
		} catch (JacksonException e) {
			throw new IllegalArgumentException("invalid hook: hooks.json", e);
		}
		if (root == null || !root.isObject()) {
			throw invalidHook("hooks.json");
		}
		for (var event : root.properties()) {
			String name = event.getKey();
			JsonNode groups = event.getValue();
			if (name.isEmpty() || (target == AssetTarget.CODEX && !CODEX_EVENTS.contains(name))
				|| (target == AssetTarget.COMMON && !COMMON_EVENTS.contains(name)) || !groups.isArray() || groups.isEmpty()) {
				throw invalidHook(name.isEmpty() ? "event name" : name);
			}
			for (int i = 0; i < groups.size(); i++) {
				String path = name + "[" + i + "]";
				JsonNode group = groups.get(i);
				if (!group.isObject()) throw invalidHook(path);
				if (target == AssetTarget.COMMON) rejectOtherKeys(group, COMMON_GROUP_KEYS, path);
				optionalString(group, "matcher", path);
				JsonNode hooks = group.get("hooks");
				if (hooks == null || !hooks.isArray() || hooks.isEmpty()) throw invalidHook(path + ".hooks");
				for (int j = 0; j < hooks.size(); j++) {
					if (target == AssetTarget.COMMON) validateCommonHandler(hooks.get(j), path + ".hooks[" + j + "]");
					else if (target == AssetTarget.CODEX) validateCodexHandler(hooks.get(j), path + ".hooks[" + j + "]");
					else validateHandler(hooks.get(j), path + ".hooks[" + j + "]");
				}
			}
		}
	}

	private static void validateCommonHandler(JsonNode hook, String path) {
		if (!hook.isObject()) throw invalidHook(path);
		rejectOtherKeys(hook, COMMON_HANDLER_KEYS, path);
		JsonNode type = hook.get("type");
		if (type == null || !type.isString() || !type.asString().equals("command")) throw invalidHook(path + ".type");
		requiredString(hook, "command", path);
		JsonNode timeout = hook.get("timeout");
		if (timeout != null && (!timeout.isIntegralNumber() || timeout.bigIntegerValue().signum() <= 0
			|| timeout.bigIntegerValue().bitLength() > 63)) throw invalidHook(path + ".timeout");
		JsonNode async = hook.get("async");
		if (async != null && !async.isBoolean()) throw invalidHook(path + ".async");
		optionalString(hook, "statusMessage", path);
	}

	private static void rejectOtherKeys(JsonNode node, java.util.Set<String> allowed, String path) {
		for (var field : node.properties()) {
			if (!allowed.contains(field.getKey())) throw invalidHook(path + "." + field.getKey());
		}
	}

	private static void validateCodexHandler(JsonNode hook, String path) {
		if (!hook.isObject()) throw invalidHook(path);
		JsonNode type = hook.get("type");
		if (type == null || !type.isString() || !type.asString().equals("command")) throw invalidHook(path + ".type");
		requiredString(hook, "command", path);
		if (hook.has("args")) throw invalidHook(path + ".args");
		JsonNode timeout = hook.get("timeout");
		if (timeout != null && (!timeout.isIntegralNumber() || timeout.bigIntegerValue().signum() < 0
			|| timeout.bigIntegerValue().bitLength() > 64)) throw invalidHook(path + ".timeout");
		JsonNode async = hook.get("async");
		if (async != null && !async.isBoolean()) throw invalidHook(path + ".async");
		optionalString(hook, "statusMessage", path);
		optionalString(hook, "commandWindows", path);
		JsonNode onFailure = hook.get("onFailure");
		if (onFailure != null && (!onFailure.isString() || !java.util.Set.of("continue", "block").contains(onFailure.asString()))) {
			throw invalidHook(path + ".onFailure");
		}
	}

	private static void validateHandler(JsonNode hook, String path) {
		if (!hook.isObject()) throw invalidHook(path);
		JsonNode type = hook.get("type");
		if (type == null || !type.isString() || !java.util.Set.of("command", "prompt", "agent").contains(type.asString())) {
			throw invalidHook(path + ".type");
		}
		if (type.asString().equals("command")) {
			requiredString(hook, "command", path);
			JsonNode args = hook.get("args");
			if (args != null) {
				if (!args.isArray()) throw invalidHook(path + ".args");
				for (JsonNode arg : args) if (!arg.isString()) throw invalidHook(path + ".args");
			}
			JsonNode async = hook.get("async");
			if (async != null && !async.isBoolean()) throw invalidHook(path + ".async");
			JsonNode shell = hook.get("shell");
			if (shell != null && (!shell.isString() || !java.util.Set.of("bash", "powershell").contains(shell.asString()))) {
				throw invalidHook(path + ".shell");
			}
		} else {
			requiredString(hook, "prompt", path);
			optionalString(hook, "model", path);
		}
		JsonNode timeout = hook.get("timeout");
		if (timeout != null && (!timeout.isNumber() || timeout.decimalValue().signum() <= 0)) throw invalidHook(path + ".timeout");
		optionalString(hook, "statusMessage", path);
		optionalString(hook, "if", path);
	}

	private static void requiredString(JsonNode node, String field, String path) {
		if (!node.has(field) || !node.get(field).isString()) throw invalidHook(path + "." + field);
	}

	private static void optionalString(JsonNode node, String field, String path) {
		if (node.has(field) && !node.get(field).isString()) throw invalidHook(path + "." + field);
	}

	private static IllegalArgumentException invalidHook(String path) {
		return new IllegalArgumentException("invalid hook: " + path);
	}

}
