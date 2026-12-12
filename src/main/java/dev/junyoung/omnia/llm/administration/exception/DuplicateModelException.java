package dev.junyoung.omnia.llm.administration.exception;

public class DuplicateModelException extends RuntimeException {

	public DuplicateModelException(String modelIdentifier) {
		super("model already exists in provider: " + modelIdentifier);
	}
}
