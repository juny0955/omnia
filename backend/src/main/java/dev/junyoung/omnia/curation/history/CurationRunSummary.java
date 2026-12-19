package dev.junyoung.omnia.curation.history;

import java.time.OffsetDateTime;
import java.util.UUID;

/** 항목 건수와 토큰은 run_item을 집계한 값이다. */
public record CurationRunSummary(UUID id, String triggerType, UUID agentId, UUID llmModelId, String model,
	String status, OffsetDateTime startedAt, OffsetDateTime finishedAt, String errorMessage, int succeededItems,
	int failedItems, long inputTokens, long outputTokens, CurationRunLearning learning) {
}
