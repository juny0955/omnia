package dev.junyoung.omnia.llm.administration.exception;

import java.util.UUID;

public class ProviderNotFoundException extends RuntimeException {

	public ProviderNotFoundException(UUID providerId) {
		super("unknown provider: " + providerId);
	}
}
