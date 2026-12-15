package dev.junyoung.omnia.llm.administration.command;

import java.util.UUID;

public record UpdateModelCommand(UUID modelId, String modelIdentifier, boolean enabled) {

	public UpdateModelCommand {
		if (modelId == null) {
			throw new IllegalArgumentException("modelId must not be null");
		}
		modelIdentifier = LlmRules.modelIdentifier(modelIdentifier);
	}
}
