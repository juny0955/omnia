package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import dev.junyoung.omnia.runtime.history.RunSummary;

public record RunResponse(UUID id, UUID agentId, UUID profileId, UUID triggerId, String kind, String triggerType,
	String status, UUID llmModelId, String model, UUID promptAssetId, Integer promptVersion, OffsetDateTime startedAt,
	OffsetDateTime finishedAt, String errorMessage, int succeededItems, int failedItems, long inputTokens,
	long outputTokens) {

	public static RunResponse from(RunSummary s) {
		return new RunResponse(s.id(), s.agentId(), s.profileId(), s.triggerId(), s.kind(), s.triggerType(),
			s.status(), s.llmModelId(), s.model(), s.promptAssetId(), s.promptVersion(), s.startedAt(),
			s.finishedAt(), s.errorMessage(), s.succeededItems(), s.failedItems(), s.inputTokens(),
			s.outputTokens());
	}
}
