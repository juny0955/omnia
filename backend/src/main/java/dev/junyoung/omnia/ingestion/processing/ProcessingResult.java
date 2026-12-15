package dev.junyoung.omnia.ingestion.processing;

import java.util.UUID;

/** Inbox 항목 처리로 다른 도메인에 생긴 변경 하나. */
public record ProcessingResult(
	String targetDomain,
	String targetType,
	UUID targetId,
	ProcessingOperation operation
) {

	public ProcessingResult {
		if (targetDomain == null || targetDomain.isBlank()) {
			throw new IllegalArgumentException("targetDomain must not be blank");
		}
		if (targetType == null || targetType.isBlank()) {
			throw new IllegalArgumentException("targetType must not be blank");
		}
		if (targetId == null) {
			throw new IllegalArgumentException("targetId must not be null");
		}
		if (operation == null) {
			throw new IllegalArgumentException("operation must not be null");
		}
	}
}
