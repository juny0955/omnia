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
	@DisplayName("훅과 플러그인은 특정 도구가 필요하다")
	void requiresSpecificTarget() {
		for (AssetType type : List.of(AssetType.HOOK, AssetType.PLUGIN)) {
			assertThatIllegalArgumentException().isThrownBy(() -> new RegisterAssetCommand(type, "name",
				AssetTarget.COMMON, null, List.of(new AssetFile("a", ""))));
		}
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

	private static RegisterAssetCommand registerHook(List<AssetFile> files) {
		return new RegisterAssetCommand(AssetType.HOOK, "hook", AssetTarget.CLAUDE_CODE, null, files);
	}

}
