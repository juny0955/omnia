package dev.junyoung.omnia.decision;

/** trueCriteria와 falseCriteria는 참과 거짓으로 볼 기준이며 생략할 수 있다. */
public record BooleanQuestion(String instructions, String trueCriteria, String falseCriteria)
	implements Question<BooleanDecision> {

	public BooleanQuestion {
		if (instructions == null || instructions.isBlank()) {
			throw new IllegalArgumentException("instructions must not be blank");
		}
		if (trueCriteria != null && trueCriteria.isBlank()) {
			throw new IllegalArgumentException("trueCriteria must not be blank");
		}
		if (falseCriteria != null && falseCriteria.isBlank()) {
			throw new IllegalArgumentException("falseCriteria must not be blank");
		}
	}

	public BooleanQuestion(String instructions) {
		this(instructions, null, null);
	}
}
