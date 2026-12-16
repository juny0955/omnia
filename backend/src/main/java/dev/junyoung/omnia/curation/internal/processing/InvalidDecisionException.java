package dev.junyoung.omnia.curation.internal.processing;

/** LLM의 결정이 규칙에 맞지 않아 반영할 수 없을 때. */
public class InvalidDecisionException extends RuntimeException {

	public InvalidDecisionException(String message) {
		super(message);
	}

	public InvalidDecisionException(String message, Throwable cause) {
		super(message, cause);
	}
}
