package dev.junyoung.omnia.llm.administration.command;

import java.util.UUID;

public record RegisterModelCommand(UUID providerId, String modelIdentifier) {

	public RegisterModelCommand {
		if (providerId == null) {
			throw new IllegalArgumentException("providerId must not be null");
		}
		modelIdentifier = LlmRules.modelIdentifier(modelIdentifier);
	}
}
