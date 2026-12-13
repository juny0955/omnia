package dev.junyoung.omnia.runtime.internal.model;

import java.time.Instant;
import java.util.UUID;

public record ItemRecord(String subjectType, UUID subjectId, ItemOutcome outcome, String result, String errorMessage,
	Instant startedAt, Instant finishedAt, Integer inputTokens, Integer outputTokens) {
}
