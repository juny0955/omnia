package dev.junyoung.omnia.decision;

import java.util.List;

/** levels는 낮은 단계부터 적으며, 점수는 0부터 시작하는 단계 번호를 기준으로 한다. */
public record ScoreQuestion(String instructions, List<String> levels) implements Question<ScoreDecision> {

	public ScoreQuestion {
		if (instructions == null || instructions.isBlank()) {
			throw new IllegalArgumentException("instructions must not be blank");
		}
		if (levels == null || levels.size() < 2) {
			throw new IllegalArgumentException("at least two levels are required");
		}
		levels = List.copyOf(levels);
	}
}
