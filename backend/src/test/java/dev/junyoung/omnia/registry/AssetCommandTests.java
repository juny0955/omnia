package dev.junyoung.omnia.registry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("자산 명령 검증")
class AssetCommandTests {
	@ParameterizedTest
	@ValueSource(strings = {"owner/repo", "owner/repo#main", "https://github.com/owner/repo.git#v1", "git@github.com:owner/repo.git#main", "ssh://git@github.com/owner/repo", "https://example.com/marketplace.json"})
	@DisplayName("지원하는 플러그인 출처를 허용한다")
	void acceptsPluginSources(String source) {
		for (AssetTarget target : List.of(AssetTarget.CLAUDE_CODE, AssetTarget.CODEX)) {
			var json = "{\"marketplace\":{\"name\":\"market\",\"source\":\"" + source + "\"},\"plugin\":\"tool\"}";
			assertThat(new RegisterAssetCommand(AssetType.PLUGIN, "plugin", target, null, List.of(new AssetFile("plugin.json", json))).files()).hasSize(1);
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {"not json", "{}", "{\"marketplace\":{},\"plugin\":\"p\"}", "{\"marketplace\":{\"name\":\"\",\"source\":\"a/b\"},\"plugin\":\"p\"}", "{\"marketplace\":{\"name\":\"a@b\",\"source\":\"a/b\"},\"plugin\":\"p\"}", "{\"marketplace\":{\"name\":\"a b\",\"source\":\"a/b\"},\"plugin\":\"p\"}", "{\"marketplace\":{\"name\":\"a\",\"source\":\"a/b\"},\"plugin\":\"p@q\"}", "{\"marketplace\":{\"name\":\"a\",\"source\":\"a/b\"},\"plugin\":\"p q\"}", "{\"marketplace\":{\"name\":\"a\",\"source\":\"\"},\"plugin\":\"p\"}", "{\"marketplace\":{\"name\":\"a\",\"source\":\"./repo\"},\"plugin\":\"p\"}", "{\"marketplace\":{\"name\":\"a\",\"source\":\"../repo\"},\"plugin\":\"p\"}", "{\"marketplace\":{\"name\":\"a\",\"source\":\"/repo\"},\"plugin\":\"p\"}", "{\"marketplace\":{\"name\":\"a\",\"source\":\"http://example.com/repo\"},\"plugin\":\"p\"}", "{\"marketplace\":{\"name\":\"a\",\"source\":\"a/b\"},\"plugin\":\"p\",\"extra\":true}"})
	@DisplayName("잘못된 플러그인 설정을 거부한다")
	void rejectsInvalidPlugin(String json) {
		assertThatIllegalArgumentException().isThrownBy(() -> new RegisterAssetCommand(AssetType.PLUGIN, "plugin", AssetTarget.CODEX, null,
			List.of(new AssetFile("plugin.json", json)))).withMessageStartingWith("invalid plugin:");
	}

	@Test
	@DisplayName("플러그인 파일과 대상을 제한한다")
	void restrictsPluginFilesAndTargets() {
		var config = new AssetFile("plugin.json", "{}");
		for (var files : List.of(List.of(new AssetFile("other", "")), List.of(config, new AssetFile("other", "")))) {
			assertThatIllegalArgumentException().isThrownBy(() -> new RegisterAssetCommand(AssetType.PLUGIN, "plugin", AssetTarget.CODEX, null, files)).withMessageStartingWith("invalid plugin:");
		}
	}
	@ParameterizedTest
	@ValueSource(strings = {"", "/absolute", "../a", "a/../b", "a//b", "a/./b", "C:/a", "a\\b", "a/"})
	@DisplayName("안전하지 않은 파일 경로를 거부한다")
	void rejectsUnsafePaths(String path) {
		assertThatIllegalArgumentException().isThrownBy(() -> new AssetFile(path, "내용"));
	}
	@Test
	@DisplayName("빈 파일 묶음과 중복 경로를 거부한다")
	void rejectsEmptyOrDuplicateFiles() {
		UUID id = UUID.randomUUID();
		assertThatIllegalArgumentException().isThrownBy(() -> new PublishAssetCommand(id, List.of()));
		assertThatIllegalArgumentException().isThrownBy(() -> new PublishAssetCommand(id,
			List.of(new AssetFile("a", "1"), new AssetFile("a", "2"))));
	}
	@Test
	@DisplayName("공통 플러그인을 허용한다")
	void acceptsCommonPlugin() {
		var json = "{\"marketplace\":{\"name\":\"market\",\"source\":\"owner/repo\"},\"plugin\":\"tool\"}";
		assertThat(new RegisterAssetCommand(AssetType.PLUGIN, "plugin", AssetTarget.COMMON, null, List.of(new AssetFile("plugin.json", json))).files()).hasSize(1);
		assertThatIllegalArgumentException().isThrownBy(() -> new RegisterAssetCommand(AssetType.PLUGIN, "plugin", AssetTarget.COMMON, null,
			List.of(new AssetFile("plugin.json", "{}")))).withMessageStartingWith("invalid plugin:");
	}

	@Test
	@DisplayName("파일 순서는 정규화하고 내용은 보존한다")
	void normalizesFileOrder() {
		var command = new PublishAssetCommand(UUID.randomUUID(), List.of(new AssetFile("z", ""), new AssetFile("a", " 내용 ")));
		assertThat(command.files()).containsExactly(new AssetFile("a", " 내용 "), new AssetFile("z", ""));
	}
	@Test
	@DisplayName("파일 내용은 십만 자까지 허용한다")
	void limitsFileContent() {
		assertThat(new AssetFile("a", "a".repeat(100_000)).content()).hasSize(100_000);
		assertThatIllegalArgumentException().isThrownBy(() -> new AssetFile("a", "a".repeat(100_001)));
		assertThat(new AssetFile("a", "😀".repeat(100_000)).content().codePointCount(0, 200_000)).isEqualTo(100_000);
		assertThatIllegalArgumentException().isThrownBy(() -> new AssetFile("a", "😀".repeat(100_001)));
	}

	@Test
	@DisplayName("버전에는 파일을 쉰 개까지 허용한다")
	void limitsFilesPerVersion() {
		var files = java.util.stream.IntStream.range(0, 51)
			.mapToObj(i -> new AssetFile("file-" + i, ""))
			.toList();
		var fifty = files.subList(0, 50);
		assertThat(new RegisterAssetCommand(AssetType.SKILL, "example", AssetTarget.COMMON, null, fifty).files()).hasSize(50);
		assertThat(new PublishAssetCommand(UUID.randomUUID(), fifty).files()).hasSize(50);
		assertThatIllegalArgumentException().isThrownBy(() -> new RegisterAssetCommand(
			AssetType.SKILL, "example", AssetTarget.COMMON, null, files));
		assertThatIllegalArgumentException().isThrownBy(() -> new PublishAssetCommand(UUID.randomUUID(), files));
	}

	@Test
	@DisplayName("지침 등록은 파일과 본문을 검증한다")
	void validatesInstructionRegistration() {
		var valid = List.of(new AssetFile("INSTRUCTION.md", "내용"));
		assertThat(new RegisterAssetCommand(AssetType.INSTRUCTION, "instruction", AssetTarget.COMMON, null, valid).files()).isEqualTo(valid);
		for (var files : invalidInstructions()) {
			assertThatIllegalArgumentException().isThrownBy(() -> new RegisterAssetCommand(AssetType.INSTRUCTION, "instruction", AssetTarget.COMMON, null, files));
		}
	}

	static List<List<AssetFile>> invalidInstructions() {
		return List.of(List.of(new AssetFile("other.md", "내용")),
			List.of(new AssetFile("INSTRUCTION.md", "내용"), new AssetFile("other.md", "내용")),
			List.of(new AssetFile("INSTRUCTION.md", " \n")),
			List.of(new AssetFile("INSTRUCTION.md", "x <!-- omnia:begin -->")),
			List.of(new AssetFile("INSTRUCTION.md", "<!-- omnia:end --> x")));
	}

	@Test
	@DisplayName("훅 설정과 평면 스크립트를 등록한다")
	void acceptsHookFiles() {
		String json = """
			{"FutureEvent":[{"matcher":"Bash","extra":true,"hooks":[
			  {"type":"command","command":"python3","args":["{{dir}}/guard.py"],"async":true,"shell":"bash","timeout":0.5,"statusMessage":"실행","if":"조건","other":{}},
			  {"type":"prompt","prompt":"확인","model":"model"},
			  {"type":"agent","prompt":"검사","model":"model"}]}]}
			""";
		var files = List.of(new AssetFile("hooks.json", json), new AssetFile("guard.py", "print('ok')"));
		assertThat(new RegisterAssetCommand(AssetType.HOOK, "hook", AssetTarget.CLAUDE_CODE, null, files).files()).hasSize(2);
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"not json", "{} {}", "[]", "{\"\":[]}", "{\"Event\":[]}", "{\"Event\":[1]}",
		"{\"Event\":[{\"matcher\":1,\"hooks\":[{}]}]}", "{\"Event\":[{}]}", "{\"Event\":[{\"hooks\":[]}]}",
		"{\"Event\":[{\"hooks\":[1]}]}", "{\"Event\":[{\"hooks\":[{\"type\":\"http\"}]}]}",
		"{\"Event\":[{\"hooks\":[{\"type\":\"mcp_tool\"}]}]}", "{\"Event\":[{\"hooks\":[{\"type\":\"command\"}]}]}",
		"{\"Event\":[{\"hooks\":[{\"type\":\"prompt\"}]}]}", "{\"Event\":[{\"hooks\":[{\"type\":\"agent\",\"prompt\":1}]}]}",
		"{\"Event\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"x\",\"args\":[1]}]}]}",
		"{\"Event\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"x\",\"async\":\"true\"}]}]}",
		"{\"Event\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"x\",\"shell\":\"sh\"}]}]}",
		"{\"Event\":[{\"hooks\":[{\"type\":\"prompt\",\"prompt\":\"x\",\"model\":null}]}]}",
		"{\"Event\":[{\"hooks\":[{\"type\":\"prompt\",\"prompt\":\"x\",\"timeout\":0}]}]}",
		"{\"Event\":[{\"hooks\":[{\"type\":\"agent\",\"prompt\":\"x\",\"statusMessage\":false}]}]}",
		"{\"Event\":[{\"hooks\":[{\"type\":\"agent\",\"prompt\":\"x\",\"if\":2}]}]}"
	})
	@DisplayName("잘못된 훅 설정을 거부한다")
	void rejectsInvalidHookJson(String json) {
		assertThatIllegalArgumentException().isThrownBy(() -> registerHook(List.of(new AssetFile("hooks.json", json))))
			.withMessageStartingWith("invalid hook:");
	}

	@Test
	@DisplayName("훅 설정 누락과 하위 폴더를 거부한다")
	void rejectsMissingHookConfigAndNestedFiles() {
		assertThatIllegalArgumentException().isThrownBy(() -> registerHook(List.of(new AssetFile("script.py", ""))))
			.withMessageContaining("hooks.json");
		assertThatIllegalArgumentException().isThrownBy(() -> registerHook(List.of(new AssetFile("hooks.json", "{}"), new AssetFile("sub/script.py", ""))))
			.withMessageContaining("sub/script.py");
		assertThatIllegalArgumentException().isThrownBy(() -> new AssetFile("sub\\script.py", ""));
	}

	@Test
	@DisplayName("잘못된 핸들러의 위치를 표시한다")
	void reportsInvalidHandlerLocation() {
		String json = "{\"PreToolUse\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"x\"},{\"type\":\"http\"}]}]}";
		assertThatIllegalArgumentException().isThrownBy(() -> registerHook(List.of(new AssetFile("hooks.json", json))))
			.withMessage("invalid hook: PreToolUse[0].hooks[1].type");
	}

	@Test
	@DisplayName("Codex 명령 훅을 등록한다")
	void acceptsCodexHook() {
		String json = """
			{"PreToolUse":[{"matcher":"Bash","hooks":[{"type":"command","command":"python3 guard.py",
			"timeout":0,"async":true,"statusMessage":"실행","commandWindows":"python guard.py","onFailure":"block"}]}]}
			""";
		assertThat(new RegisterAssetCommand(AssetType.HOOK, "codex-hook", AssetTarget.CODEX, null,
			List.of(new AssetFile("hooks.json", json))).files()).hasSize(1);
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"{\"PreToolUse\":[{\"hooks\":[{\"type\":\"prompt\",\"prompt\":\"x\"}]}]}",
		"{\"PreToolUse\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"x\",\"args\":[]}]}]}",
		"{\"PreToolUse\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"x\",\"timeout\":1.5}]}]}",
		"{\"PreToolUse\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"x\",\"timeout\":-1}]}]}",
		"{\"Unknown\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"x\"}]}]}",
		"{\"Stop\":[{\"matcher\":1,\"hooks\":[{\"type\":\"command\",\"command\":\"x\"}]}]}",
		"{\"Stop\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"x\",\"onFailure\":\"ignore\"}]}]}"
	})
	@DisplayName("Codex 형식에 맞지 않는 훅을 거부한다")
	void rejectsInvalidCodexHook(String json) {
		assertThatIllegalArgumentException().isThrownBy(() -> new RegisterAssetCommand(AssetType.HOOK, "hook", AssetTarget.CODEX, null,
			List.of(new AssetFile("hooks.json", json)))).withMessageStartingWith("invalid hook:");
	}

	@Test
	@DisplayName("공통 명령 훅을 허용한다")
	void acceptsCommonHook() {
		String json = """
			{"PreToolUse":[{"matcher":"Bash","hooks":[{"type":"command","command":"python3 {{dir}}/guard.py",
			"timeout":10,"async":true,"statusMessage":"실행"}]}],"Stop":[{"hooks":[{"type":"command","command":"x"}]}]}
			""";
		var files = List.of(new AssetFile("hooks.json", json), new AssetFile("guard.py", "print('ok')"));
		assertThat(new RegisterAssetCommand(AssetType.HOOK, "hook", AssetTarget.COMMON, null, files).files()).hasSize(2);
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"{\"InstructionsLoaded\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"x\"}]}]}",
		"{\"PreModelRequest\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"x\"}]}]}",
		"{\"Stop\":[{\"hooks\":[{\"type\":\"prompt\",\"prompt\":\"x\"}]}]}",
		"{\"Stop\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"x\",\"args\":[]}]}]}",
		"{\"Stop\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"x\",\"shell\":\"bash\"}]}]}",
		"{\"Stop\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"x\",\"if\":\"y\"}]}]}",
		"{\"Stop\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"x\",\"commandWindows\":\"y\"}]}]}",
		"{\"Stop\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"x\",\"onFailure\":\"block\"}]}]}",
		"{\"Stop\":[{\"extra\":1,\"hooks\":[{\"type\":\"command\",\"command\":\"x\"}]}]}",
		"{\"Stop\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"x\",\"timeout\":-1}]}]}",
		"{\"Stop\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"x\",\"timeout\":0}]}]}",
		"{\"Stop\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"x\",\"timeout\":1.5}]}]}"
	})
	@DisplayName("공통 훅의 교집합 밖 설정을 거부한다")
	void rejectsNonCommonHook(String json) {
		assertThatIllegalArgumentException().isThrownBy(() -> new RegisterAssetCommand(AssetType.HOOK, "hook", AssetTarget.COMMON, null,
			List.of(new AssetFile("hooks.json", json)))).withMessageStartingWith("invalid hook:");
	}

	private static RegisterAssetCommand registerHook(List<AssetFile> files) {
		return new RegisterAssetCommand(AssetType.HOOK, "hook", AssetTarget.CLAUDE_CODE, null, files);
	}

}
