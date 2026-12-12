package dev.junyoung.omnia.llm.administration.exception;

public class DuplicateProviderException extends RuntimeException {

	public DuplicateProviderException(String name) {
		super("provider already exists: " + name);
	}
}
