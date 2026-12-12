package dev.junyoung.omnia.llm.administration.exception;

import java.util.UUID;

public class ModelNotFoundException extends RuntimeException {

	public ModelNotFoundException(UUID modelId) {
		super("unknown model: " + modelId);
	}
}
