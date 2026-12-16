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
}
