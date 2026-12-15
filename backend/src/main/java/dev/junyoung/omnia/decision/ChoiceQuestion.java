package dev.junyoung.omnia.decision;

import java.util.Map;

/** choices는 선택지 이름 → 설명이다. */
public record ChoiceQuestion(String instructions, Map<String, String> choices) implements Question<ChoiceDecision> {

	public ChoiceQuestion {
		if (instructions == null || instructions.isBlank()) {
			throw new IllegalArgumentException("instructions must not be blank");
		}
		if (choices == null || choices.size() < 2) {
			throw new IllegalArgumentException("at least two choices are required");
		}
		choices = Map.copyOf(choices);
	}
}
