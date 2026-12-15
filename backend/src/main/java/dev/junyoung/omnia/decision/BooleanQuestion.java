package dev.junyoung.omnia.decision;

public record BooleanQuestion(String instructions) implements Question<BooleanDecision> {

	public BooleanQuestion {
		if (instructions == null || instructions.isBlank()) {
			throw new IllegalArgumentException("instructions must not be blank");
		}
	}
}
