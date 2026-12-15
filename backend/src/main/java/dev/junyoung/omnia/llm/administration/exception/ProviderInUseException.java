package dev.junyoung.omnia.llm.administration.exception;

import java.util.UUID;

public class ProviderInUseException extends RuntimeException {

	public ProviderInUseException(UUID providerId) {
		super("provider still has models: " + providerId);
	}
}
