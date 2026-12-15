package dev.junyoung.omnia.ingestion.processing;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNoException;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("처리 결과 값 검증")
class ProcessingResultTests {

	@Test
	@DisplayName("모든 값이 있으면 생성된다")
	void createsWithAllValues() {
		assertThatNoException().isThrownBy(() ->
			new ProcessingResult("knowledge", "document", UUID.randomUUID(), ProcessingOperation.CREATE));
	}

	@Test
	@DisplayName("도메인이 비어 있으면 거부한다")
	void rejectsBlankDomain() {
		assertThatIllegalArgumentException().isThrownBy(() ->
			new ProcessingResult(" ", "document", UUID.randomUUID(), ProcessingOperation.CREATE));
	}

	@Test
	@DisplayName("대상 종류가 비어 있으면 거부한다")
	void rejectsBlankType() {
		assertThatIllegalArgumentException().isThrownBy(() ->
			new ProcessingResult("knowledge", "", UUID.randomUUID(), ProcessingOperation.CREATE));
	}

	@Test
	@DisplayName("대상 ID가 없으면 거부한다")
	void rejectsNullTargetId() {
		assertThatIllegalArgumentException().isThrownBy(() ->
			new ProcessingResult("knowledge", "document", null, ProcessingOperation.CREATE));
	}

	@Test
	@DisplayName("작업 종류가 없으면 거부한다")
	void rejectsNullOperation() {
		assertThatIllegalArgumentException().isThrownBy(() ->
			new ProcessingResult("knowledge", "document", UUID.randomUUID(), null));
	}
}
