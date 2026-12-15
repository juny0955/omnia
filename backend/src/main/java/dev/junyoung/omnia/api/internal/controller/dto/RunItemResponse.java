package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import dev.junyoung.omnia.runtime.history.RunItemSummary;

public record RunItemResponse(UUID id, String subjectType, UUID subjectId, String outcome, String result,
	String errorMessage, OffsetDateTime startedAt, OffsetDateTime finishedAt, Integer inputTokens,
	Integer outputTokens) {

	public static RunItemResponse from(RunItemSummary s) {
		return new RunItemResponse(s.id(), s.subjectType(), s.subjectId(), s.outcome(), s.result(),
			s.errorMessage(), s.startedAt(), s.finishedAt(), s.inputTokens(), s.outputTokens());
	}
}
