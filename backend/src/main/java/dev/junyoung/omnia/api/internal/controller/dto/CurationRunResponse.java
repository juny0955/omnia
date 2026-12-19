package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import dev.junyoung.omnia.curation.history.CurationRunSummary;
import dev.junyoung.omnia.curation.history.CurationRunLearning;

public record CurationRunResponse(UUID id, String triggerType, UUID agentId, UUID llmModelId, String model,
	String status, OffsetDateTime startedAt, OffsetDateTime finishedAt, String errorMessage, int succeededItems,
	int failedItems, long inputTokens, long outputTokens, CurationRunLearning learning) {

	public static CurationRunResponse from(CurationRunSummary s) {
		return new CurationRunResponse(s.id(), s.triggerType(), s.agentId(), s.llmModelId(), s.model(), s.status(),
			s.startedAt(), s.finishedAt(), s.errorMessage(), s.succeededItems(), s.failedItems(), s.inputTokens(),
			s.outputTokens(), s.learning());
	}
}
