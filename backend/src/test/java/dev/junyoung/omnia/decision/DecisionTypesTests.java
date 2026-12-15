package dev.junyoung.omnia.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("판단 공개 타입")
class DecisionTypesTests {

	@Test
	@DisplayName("정책은 id와 질문이 있어야 한다")
	void policyRequiresIdAndQuestion() {
		BooleanQuestion question = new BooleanQuestion("가치가 있는가?");

		assertThat(new Policy<>("inbox.retention-value", question).id()).isEqualTo("inbox.retention-value");
		assertThatThrownBy(() -> new Policy<>(" ", question)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Policy<>(null, question)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Policy<>("id", null)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("질문은 지시문이 비어 있으면 안 된다")
	void questionsRequireInstructions() {
		Map<String, String> choices = Map.of("a", "가", "b", "나");
		List<String> levels = List.of("낮음", "높음");

		assertThatThrownBy(() -> new BooleanQuestion(" ")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new ChoiceQuestion(null, choices)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new ScoreQuestion("", levels)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("선택지와 단계는 둘 이상이어야 한다")
	void requiresAtLeastTwoOptions() {
		assertThatThrownBy(() -> new ChoiceQuestion("질문", Map.of("a", "가")))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new ChoiceQuestion("질문", null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new ScoreQuestion("질문", List.of("하나")))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new ScoreQuestion("질문", null)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("선택지는 넣은 순서를 유지하고 바꿀 수 없다")
	void choicesKeepOrderAndAreImmutable() {
		Map<String, String> source = new LinkedHashMap<>();
		source.put("z", "마지막처럼 보이지만 첫째");
		source.put("a", "둘째");
		source.put("m", "셋째");

		ChoiceQuestion question = new ChoiceQuestion("질문", source);
		source.put("x", "나중에 추가");

		assertThat(question.choices().keySet()).containsExactly("z", "a", "m");
		assertThatThrownBy(() -> question.choices().put("q", "추가")).isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	@DisplayName("Boolean 질문의 참과 거짓 기준은 생략할 수 있지만 주면 비어 있으면 안 된다")
	void booleanCriteria() {
		BooleanQuestion plain = new BooleanQuestion("질문");
		assertThat(plain.trueCriteria()).isNull();
		assertThat(plain.falseCriteria()).isNull();

		BooleanQuestion full = new BooleanQuestion("질문", "참 기준", "거짓 기준");
		assertThat(full.trueCriteria()).isEqualTo("참 기준");
		assertThat(full.falseCriteria()).isEqualTo("거짓 기준");
		assertThat(new BooleanQuestion("질문", "참 기준", null).falseCriteria()).isNull();

		assertThatThrownBy(() -> new BooleanQuestion("질문", " ", null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new BooleanQuestion("질문", null, "")).isInstanceOf(IllegalArgumentException.class);
	}
}
