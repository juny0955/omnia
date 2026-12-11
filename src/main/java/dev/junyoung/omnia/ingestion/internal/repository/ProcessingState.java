package dev.junyoung.omnia.ingestion.internal.repository;

import java.time.OffsetDateTime;

import dev.junyoung.omnia.ingestion.InboxStatus;

public record ProcessingState(
	InboxStatus status,
	int attemptCount,
	OffsetDateTime startedAt
) {
}
