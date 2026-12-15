package dev.junyoung.omnia.decision;

import java.util.Map;

public record ChoiceDecision(String choice, Map<String, Double> probabilities) implements Decision {

	public ChoiceDecision {
		probabilities = Map.copyOf(probabilities);
	}
}
