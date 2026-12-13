package dev.junyoung.omnia.runtime.history;

import java.time.OffsetDateTime;
import java.util.UUID;

public record RunItemSummary(UUID id, String subjectType, UUID subjectId, String outcome, String result,
	String errorMessage, OffsetDateTime startedAt, OffsetDateTime finishedAt, Integer inputTokens,
	Integer outputTokens) {
}
