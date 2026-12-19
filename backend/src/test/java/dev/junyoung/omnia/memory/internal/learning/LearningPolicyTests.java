package dev.junyoung.omnia.memory.internal.learning;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import dev.junyoung.omnia.memory.ExperienceView;
import dev.junyoung.omnia.memory.MemoryView;
import dev.junyoung.omnia.memory.learning.LearningDecision;
import dev.junyoung.omnia.memory.learning.LearningDecision.Finding;

@DisplayName("학습 정책")
class LearningPolicyTests {

	UUID project = UUID.randomUUID();

	private ExperienceView experience(String type, String observation, UUID taskId, UUID projectId) {
		return new ExperienceView(UUID.randomUUID(), type, "상황", observation, "피드백", projectId, taskId, UUID.randomUUID());
	}

	private MemoryView rule(String scope, String key, String status, String content) {
		return new MemoryView(UUID.randomUUID(), "제목", content, scope, key, status, 1);
	}

	@Test
	@DisplayName("공백과 대소문자만 다른 재전송은 같은 키다")
	void normalizesRetransmission() {
		UUID task = UUID.randomUUID();

		assertThat(LearningPolicy.dedupKey(experience("CORRECTION", "Use  TABS", task, null)))
			.isEqualTo(LearningPolicy.dedupKey(experience("CORRECTION", " use tabs ", task, null)));
	}

	@Test
	@DisplayName("작업이 다르면 같은 내용도 다른 키다")
	void differentTaskDiffersKey() {
		assertThat(LearningPolicy.dedupKey(experience("CORRECTION", "탭", UUID.randomUUID(), null)))
			.isNotEqualTo(LearningPolicy.dedupKey(experience("CORRECTION", "탭", UUID.randomUUID(), null)));
	}

	@Test
	@DisplayName("명시적 선호 1회면 기준을 채우지만 모델이 명시라고 해도 선호 유형이 아니면 채우지 못한다")
	void explicitPreferenceRequiresPreferenceType() {
		assertThat(LearningPolicy.ready(List.of(experience("PREFERENCE", "탭을 쓴다", null, null)), true)).isTrue();
		assertThat(LearningPolicy.ready(List.of(experience("PREFERENCE", "탭을 쓴다", null, null)), false)).isFalse();
		assertThat(LearningPolicy.ready(List.of(experience("FEEDBACK", "탭을 쓴다", null, null)), true)).isFalse();
	}

	@Test
	@DisplayName("교정은 독립 작업 2개, 성공은 독립 작업 3개가 있어야 한다")
	void independentTaskThresholds() {
		UUID a = UUID.randomUUID();
		UUID b = UUID.randomUUID();
		UUID c = UUID.randomUUID();

		assertThat(LearningPolicy.ready(List.of(experience("CORRECTION", "x", a, null),
			experience("CORRECTION", "y", a, null)), false)).isFalse();
		assertThat(LearningPolicy.ready(List.of(experience("CORRECTION", "x", a, null),
			experience("CORRECTION", "y", b, null)), false)).isTrue();
		assertThat(LearningPolicy.ready(List.of(experience("SUCCESS", "x", a, null), experience("SUCCESS", "y", b, null),
			experience("SUCCESS", "z", b, null)), false)).isFalse();
		assertThat(LearningPolicy.ready(List.of(experience("SUCCESS", "x", a, null), experience("SUCCESS", "y", b, null),
			experience("SUCCESS", "z", c, null)), false)).isTrue();
	}

	@Test
	@DisplayName("작업 id가 없는 경험은 독립 작업으로 세지 않는다")
	void tasklessExperiencesDoNotCount() {
		assertThat(LearningPolicy.ready(List.of(experience("CORRECTION", "x", null, null),
			experience("CORRECTION", "y", null, null), experience("CORRECTION", "z", null, null)), false)).isFalse();
	}

	@Test
	@DisplayName("근거가 단일 프로젝트에서만 나오면 프로젝트 범위, 아니면 전역이다")
	void derivesScope() {
		UUID other = UUID.randomUUID();

		assertThat(LearningPolicy.scope(List.of(experience("SUCCESS", "x", null, project), experience("SUCCESS", "y", null, null))))
			.isEqualTo(new LearningPolicy.Scope("PROJECT", project.toString()));
		assertThat(LearningPolicy.scope(List.of(experience("SUCCESS", "x", null, project), experience("SUCCESS", "y", null, other))))
			.isEqualTo(new LearningPolicy.Scope("GLOBAL", null));
		assertThat(LearningPolicy.scope(List.of(experience("SUCCESS", "x", null, null))))
			.isEqualTo(new LearningPolicy.Scope("GLOBAL", null));
	}

	@Test
	@DisplayName("범위와 본문이 같은 규칙만 같은 규칙으로 본다")
	void findsSameRule() {
		MemoryView global = rule("GLOBAL", null, "REJECTED", "탭을  쓴다");
		MemoryView scoped = rule("PROJECT", project.toString(), "ACTIVE", "탭을 쓴다");

		assertThat(LearningPolicy.findSame(List.of(scoped, global), new LearningPolicy.Scope("GLOBAL", null), "탭을 쓴다"))
			.contains(global);
		assertThat(LearningPolicy.findSame(List.of(scoped), new LearningPolicy.Scope("GLOBAL", null), "탭을 쓴다")).isEmpty();
	}

	@Test
	@DisplayName("거절·보관한 규칙만 억제 대상이다")
	void suppressesRejectedAndArchived() {
		assertThat(LearningPolicy.suppressed(rule("GLOBAL", null, "REJECTED", "x"))).isTrue();
		assertThat(LearningPolicy.suppressed(rule("GLOBAL", null, "ARCHIVED", "x"))).isTrue();
		assertThat(LearningPolicy.suppressed(rule("GLOBAL", null, "ACTIVE", "x"))).isFalse();
		assertThat(LearningPolicy.suppressed(rule("GLOBAL", null, "SUSPENDED", "x"))).isFalse();
	}

	private static Finding finding(String action, List<Integer> experiences, Integer rule, String title, String content) {
		return new Finding(action, experiences, title, content, rule, false, "이유");
	}

	@Test
	@DisplayName("모델 출력은 범위를 벗어난 ref, 알 수 없는 action, 빠진 본문을 버린다")
	void validatesModelOutput() {
		var decision = new LearningDecision(List.of(
			finding("NEW", List.of(0), null, "제목", "본문"),
			finding("NEW", List.of(5), null, "제목", "본문"),
			finding("DELETE", List.of(1), null, "제목", "본문"),
			finding("NEW", List.of(1), null, " ", "본문"),
			finding("SUPPORT", List.of(1), null, "", ""),
			finding("SUPPORT", List.of(1), 3, "", ""),
			finding("CONFLICT", List.of(1, 1), 0, "", ""),
			finding("CONFLICT", List.of(1), 0, "", "")));

		List<Finding> valid = LearningPolicy.validate(decision, 2, 1);

		assertThat(valid).extracting(Finding::action).containsExactly("NEW", "CONFLICT");
	}

	@Test
	@DisplayName("새 규칙 제안은 모델이 채운 규칙 번호를 무시한다")
	void ignoresRuleOfNewFinding() {
		var decision = new LearningDecision(List.of(finding("NEW", List.of(0), 0, "제목", "본문")));

		assertThat(LearningPolicy.validate(decision, 1, 0)).singleElement().extracting(Finding::rule).isNull();
	}

	@Test
	@DisplayName("한 경험은 첫 항목에만 쓰고 항목 수와 길이를 제한한다")
	void limitsReuseAndSize() {
		var decision = new LearningDecision(List.of(
			finding("NEW", List.of(0), null, "a", "b"),
			finding("NEW", List.of(0, 1), null, "c", "d"),
			finding("NEW", List.of(2), null, "e".repeat(101), "f"),
			finding("NEW", List.of(3), null, "g", "h".repeat(1001))));

		assertThat(LearningPolicy.validate(decision, 4, 0)).extracting(Finding::title).containsExactly("a");
		assertThat(LearningPolicy.validate(new LearningDecision(null), 1, 0)).isEmpty();
	}
}
