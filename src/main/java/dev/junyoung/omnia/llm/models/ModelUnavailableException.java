package dev.junyoung.omnia.llm.models;

import java.util.UUID;

public class ModelUnavailableException extends RuntimeException {

	public ModelUnavailableException(UUID modelId) {
		super("model or its provider is disabled: " + modelId);
	}
}
