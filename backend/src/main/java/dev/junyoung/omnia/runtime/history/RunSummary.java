package dev.junyoung.omnia.runtime.history;

import java.time.OffsetDateTime;
import java.util.UUID;

/** 항목 건수와 토큰은 run_item을 집계한 값이다. */
public record RunSummary(UUID id, UUID agentId, UUID profileId, UUID triggerId, String kind, String triggerType,
	String status, UUID llmModelId, String model, UUID promptAssetId, Integer promptVersion, OffsetDateTime startedAt,
	OffsetDateTime finishedAt, String errorMessage, int succeededItems, int failedItems, long inputTokens,
	long outputTokens) {
}
