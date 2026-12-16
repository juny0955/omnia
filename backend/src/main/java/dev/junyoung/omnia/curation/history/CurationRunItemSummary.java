package dev.junyoung.omnia.curation.history;

import java.time.OffsetDateTime;
import java.util.UUID;

public record CurationRunItemSummary(UUID id, UUID inboxId, String outcome, String result, String errorMessage,
	OffsetDateTime startedAt, OffsetDateTime finishedAt, Integer inputTokens, Integer outputTokens) {
}
