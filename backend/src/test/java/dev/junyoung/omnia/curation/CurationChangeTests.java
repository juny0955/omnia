package dev.junyoung.omnia.curation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNoException;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import dev.junyoung.omnia.knowledge.LinkRelation;

@DisplayName("큐레이션 변경 값 검증")
class CurationChangeTests {

	private CreateChange create(String ref) {
		return new CreateChange(ref, "제목", "요약", "본문", List.of(1), null, null);
	}

	@Test
	@DisplayName("ref는 생략할 수 있다")
	void allowsMissingRef() {
		assertThat(create(null).ref()).isNull();
	}

	@Test
	@DisplayName("ref의 앞뒤 공백은 제거한다")
	void stripsRef() {
		assertThat(create("  p1 ").ref()).isEqualTo("p1");
	}

	@Test
	@DisplayName("ref가 비어 있으면 거부한다")
	void rejectsBlankRef() {
		assertThatIllegalArgumentException().isThrownBy(() -> create(" "));
	}

	@Test
	@DisplayName("수정은 문서 id가 필수다")
	void updateRequiresId() {
		assertThatIllegalArgumentException().isThrownBy(() ->
			new UpdateChange(null, "제목", null, null, null, null, null));
	}

	@Test
	@DisplayName("문서 지정은 id와 ref 중 하나만 받는다")
	void targetRequiresExactlyOne() {
		assertThatNoException().isThrownBy(() -> DocumentTarget.ofId(UUID.randomUUID()));
		assertThatNoException().isThrownBy(() -> DocumentTarget.ofRef("p1"));
		assertThatIllegalArgumentException().isThrownBy(() -> new DocumentTarget(null, null));
		assertThatIllegalArgumentException().isThrownBy(() -> new DocumentTarget(UUID.randomUUID(), "p1"));
	}

	@Test
	@DisplayName("연결은 양쪽 문서와 관계가 필수다")
	void linkRequiresAllParts() {
		DocumentTarget target = DocumentTarget.ofRef("p1");

		assertThatIllegalArgumentException().isThrownBy(() -> new LinkChange(null, target, LinkRelation.PART_OF));
		assertThatIllegalArgumentException().isThrownBy(() -> new LinkChange(target, null, LinkRelation.PART_OF));
		assertThatIllegalArgumentException().isThrownBy(() -> new LinkChange(target, target, null));
	}

	@Test
	@DisplayName("결과 목록은 복사해서 보관한다")
	void resultCopiesList() {
		var applied = new java.util.ArrayList<AppliedChange>();
		CurationResult result = new CurationResult(applied);

		applied.add(new AppliedDocument(null, UUID.randomUUID(), null));

		assertThat(result.applied()).isEmpty();
	}
}
