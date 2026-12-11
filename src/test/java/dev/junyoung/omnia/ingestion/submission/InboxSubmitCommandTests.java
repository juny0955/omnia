package dev.junyoung.omnia.ingestion.submission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("InboxSubmitCommand 입력 검증")
class InboxSubmitCommandTests {

	private final UUID agent = UUID.randomUUID();

	@Test
	@DisplayName("content가 비어 있으면 거부한다")
	void rejectsBlankContent() {
		assertThatThrownBy(() -> new InboxSubmitCommand("t", "  ", Map.of(), agent))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new InboxSubmitCommand("t", null, Map.of(), agent))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("content가 100,000자를 넘으면 거부하고 100,000자까지는 허용한다")
	void limitsContentLength() {
		assertThat(new InboxSubmitCommand("t", "x".repeat(100_000), Map.of(), agent).content()).hasSize(100_000);
		assertThatThrownBy(() -> new InboxSubmitCommand("t", "x".repeat(100_001), Map.of(), agent))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("제출자가 없으면 거부한다")
	void rejectsMissingSubmitter() {
		assertThatThrownBy(() -> new InboxSubmitCommand("t", "c", Map.of(), null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("생략한 값은 기본값으로 채운다")
	void appliesDefaults() {
		InboxSubmitCommand command = new InboxSubmitCommand(null, "c", null, agent);

		assertThat(command.metadata()).isEmpty();
		assertThat(command.title()).isNull();
	}

	@Test
	@DisplayName("metadata는 방어적으로 복사한다")
	void metadataIsDefensivelyCopied() {
		Map<String, Object> source = new java.util.HashMap<>();
		source.put("k", "v");
		InboxSubmitCommand command = new InboxSubmitCommand("t", "c", source, agent);

		source.put("other", "x");

		assertThat(command.metadata()).containsOnlyKeys("k");
	}
}
