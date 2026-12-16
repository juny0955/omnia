package dev.junyoung.omnia.curation.internal.processing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import dev.junyoung.omnia.curation.CreateChange;
import dev.junyoung.omnia.curation.LinkChange;
import dev.junyoung.omnia.curation.UpdateChange;
import dev.junyoung.omnia.curation.internal.executor.CurationDecision;
import dev.junyoung.omnia.knowledge.LinkRelation;
import dev.junyoung.omnia.curation.internal.executor.CurationDecision.Action;
import dev.junyoung.omnia.curation.internal.executor.CurationDecision.Change;
import dev.junyoung.omnia.curation.internal.executor.CurationDecision.ChangeType;

@DisplayName("큐레이션 결정 검증")
class DecisionValidatorTests {

	DecisionValidator validator = new DecisionValidator(3);
	UUID read = UUID.randomUUID();

	private Change create(String ref) {
		return new Change(ChangeType.CREATE, ref, null, "제목", "요약", "본문", null, List.of("새태그"), null, null, null,
			null, null, null);
	}

	private Change update(UUID id, String body) {
		return new Change(ChangeType.UPDATE, null, id, "새 제목", null, body, null, null, null, null, null, null,
			null, null);
	}

	private ValidDecision complete(Change... changes) {
		return validator.validate(new CurationDecision(Action.COMPLETE, null, List.of(changes)), Set.of(read),
			Set.of());
	}

	@Test
	@DisplayName("생성·수정·연결을 반영 가능한 변경으로 바꾼다")
	void mapsAllChangeTypes() {
		Change link = new Change(ChangeType.LINK, null, null, null, null, null, null, null, null, read, null, null,
			"a", LinkRelation.RELATED);

		ValidDecision decision = complete(create("a"), update(read, null), link);

		assertThat(decision.action()).isEqualTo(Action.COMPLETE);
		assertThat(decision.changes()).hasSize(3);
		assertThat(decision.changes().get(0)).isInstanceOf(CreateChange.class);
		assertThat(decision.changes().get(1)).isInstanceOf(UpdateChange.class);
		assertThat(decision.changes().get(2)).isInstanceOf(LinkChange.class);
	}

	@Test
	@DisplayName("변경이 없는 COMPLETE도 허용한다")
	void emptyCompleteIsAllowed() {
		assertThat(complete().changes()).isEmpty();
		assertThat(validator.validate(new CurationDecision(Action.COMPLETE, null, null), Set.of(), Set.of()).changes())
			.isEmpty();
	}

	@Test
	@DisplayName("읽지 않은 문서는 수정할 수 없다")
	void rejectsUpdateOfUnreadDocument() {
		assertThatThrownBy(() -> complete(update(UUID.randomUUID(), null)))
			.isInstanceOf(InvalidDecisionException.class).hasMessageContaining("읽지 않은");
	}

	@Test
	@DisplayName("본문이 잘려 읽힌 문서의 본문은 바꿀 수 없지만 다른 필드는 바꿀 수 있다")
	void truncatedDocumentBodyIsProtected() {
		var decisionWithBody = new CurationDecision(Action.COMPLETE, null, List.of(update(read, "덮어쓰기")));
		var decisionWithoutBody = new CurationDecision(Action.COMPLETE, null, List.of(update(read, null)));

		assertThatThrownBy(() -> validator.validate(decisionWithBody, Set.of(read), Set.of(read)))
			.isInstanceOf(InvalidDecisionException.class).hasMessageContaining("잘려");
		assertThat(validator.validate(decisionWithoutBody, Set.of(read), Set.of(read)).changes()).hasSize(1);
	}

	@Test
	@DisplayName("변경 개수가 상한을 넘으면 거부한다")
	void rejectsTooManyChanges() {
		assertThatThrownBy(() -> complete(create("a"), create("b"), create("c"), create("d")))
			.isInstanceOf(InvalidDecisionException.class).hasMessageContaining("최대 3개");
	}

	@Test
	@DisplayName("REJECT는 사유가 필수이고 변경을 넣을 수 없다")
	void rejectRules() {
		ValidDecision ok = validator.validate(new CurationDecision(Action.REJECT, " 중복된 내용 ", null), Set.of(),
			Set.of());

		assertThat(ok.action()).isEqualTo(Action.REJECT);
		assertThat(ok.reason()).isEqualTo("중복된 내용");
		assertThatThrownBy(() -> validator.validate(new CurationDecision(Action.REJECT, " ", null), Set.of(), Set.of()))
			.isInstanceOf(InvalidDecisionException.class);
		assertThatThrownBy(() -> validator.validate(new CurationDecision(Action.REJECT, "사유", List.of(create("a"))),
			Set.of(), Set.of())).isInstanceOf(InvalidDecisionException.class);
	}

	@Test
	@DisplayName("action이나 변경 type이 없으면 거부한다")
	void rejectsMissingFields() {
		assertThatThrownBy(() -> validator.validate(new CurationDecision(null, null, null), Set.of(), Set.of()))
			.isInstanceOf(InvalidDecisionException.class);
		assertThatThrownBy(() -> validator.validate(null, Set.of(), Set.of()))
			.isInstanceOf(InvalidDecisionException.class);
		Change noType = new Change(null, null, null, "t", null, null, null, null, null, null, null, null, null, null);
		assertThatThrownBy(() -> complete(noType)).isInstanceOf(InvalidDecisionException.class);
	}

	@Test
	@DisplayName("변경 필드가 규칙에 어긋나면 어떤 변경인지 알려 주며 거부한다")
	void wrapsFieldViolations() {
		Change blankRef = create(" ");
		Change badLink = new Change(ChangeType.LINK, null, null, null, null, null, null, null, null, read, "a", null,
			"b", LinkRelation.RELATED);
		Change noId = update(null, null);

		assertThatThrownBy(() -> complete(blankRef)).isInstanceOf(InvalidDecisionException.class)
			.hasMessageContaining("CREATE");
		assertThatThrownBy(() -> complete(badLink)).isInstanceOf(InvalidDecisionException.class)
			.hasMessageContaining("LINK");
		assertThatThrownBy(() -> complete(noId)).isInstanceOf(InvalidDecisionException.class)
			.hasMessageContaining("UPDATE");
	}
}
