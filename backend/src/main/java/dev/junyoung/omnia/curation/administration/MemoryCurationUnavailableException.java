package dev.junyoung.omnia.curation.administration;

public class MemoryCurationUnavailableException extends IllegalStateException {
	public MemoryCurationUnavailableException(String message) { super(message); }
	public MemoryCurationUnavailableException(String message, Throwable cause) { super(message, cause); }
}
