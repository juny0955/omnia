package dev.junyoung.omnia.registry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNoException;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("자산 명령 값 검증")
class AssetCommandTests {

	private static final UUID ASSET_ID = UUID.randomUUID();

	@Test
	@DisplayName("등록 요청은 설명 없이도 만들 수 있다")
	void allowsMissingDescription() {
		var command = new RegisterAssetCommand(AssetType.PROMPT, "curator", null, "본문");

		assertThat(command.description()).isNull();
	}

	@Test
	@DisplayName("공백뿐인 설명은 없는 것으로 본다")
	void treatsBlankDescriptionAsMissing() {
		var command = new RegisterAssetCommand(AssetType.PROMPT, "curator", "   ", "본문");

		assertThat(command.description()).isNull();
	}

	@Test
	@DisplayName("설명의 앞뒤 공백은 제거한다")
	void stripsDescription() {
		var command = new RegisterAssetCommand(AssetType.PROMPT, "curator", " 큐레이터 ", "본문");

		assertThat(command.description()).isEqualTo("큐레이터");
	}

	@Test
	@DisplayName("설명이 너무 길면 거부한다")
	void rejectsLongDescription() {
		String description = "a".repeat(AssetRules.DESCRIPTION_MAX + 1);

		assertThatIllegalArgumentException()
			.isThrownBy(() -> new RegisterAssetCommand(AssetType.PROMPT, "curator", description, "본문"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"curator", "curator-v2", "a", "a1-b2-c3"})
	@DisplayName("소문자·숫자·하이픈 이름은 허용한다")
	void acceptsValidNames(String name) {
		assertThatNoException().isThrownBy(() -> new RegisterAssetCommand(AssetType.PROMPT, name, null, "본문"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"", " ", "Curator", "큐레이터", "cura tor", "-curator", "curator-", "cura--tor", "cura_tor", "cura/tor"})
	@DisplayName("허용되지 않는 이름은 거부한다")
	void rejectsInvalidNames(String name) {
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new RegisterAssetCommand(AssetType.PROMPT, name, null, "본문"));
	}

	@Test
	@DisplayName("이름이 너무 길면 거부한다")
	void rejectsLongName() {
		String name = "a".repeat(AssetRules.NAME_MAX + 1);

		assertThatIllegalArgumentException()
			.isThrownBy(() -> new RegisterAssetCommand(AssetType.PROMPT, name, null, "본문"));
	}

	@Test
	@DisplayName("등록 요청의 이름과 타입은 null일 수 없다")
	void rejectsNullNameAndType() {
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new RegisterAssetCommand(AssetType.PROMPT, null, null, "본문"));
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new RegisterAssetCommand(null, "curator", null, "본문"));
	}

	@Test
	@DisplayName("게시 요청의 자산 id는 null일 수 없다")
	void rejectsNullAssetId() {
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new PublishAssetCommand(null, "본문"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "  ", "\n\t"})
	@DisplayName("본문이 비어 있으면 거부한다")
	void rejectsBlankBody(String body) {
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new RegisterAssetCommand(AssetType.PROMPT, "curator", null, body));
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new PublishAssetCommand(ASSET_ID, body));
	}

	@Test
	@DisplayName("본문이 null이면 거부한다")
	void rejectsNullBody() {
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new PublishAssetCommand(ASSET_ID, null));
	}

	@Test
	@DisplayName("본문이 한도를 넘으면 거부하고 한도까지는 허용한다")
	void enforcesBodyLimit() {
		assertThatNoException()
			.isThrownBy(() -> new PublishAssetCommand(ASSET_ID, "a".repeat(AssetRules.BODY_MAX)));
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new PublishAssetCommand(ASSET_ID, "a".repeat(AssetRules.BODY_MAX + 1)));
	}

	@Test
	@DisplayName("본문의 앞뒤 공백은 그대로 둔다")
	void keepsBodyWhitespace() {
		var command = new PublishAssetCommand(ASSET_ID, "\n본문\n");

		assertThat(command.body()).isEqualTo("\n본문\n");
	}
}
