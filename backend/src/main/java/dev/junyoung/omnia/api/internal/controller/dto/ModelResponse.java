package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import dev.junyoung.omnia.llm.administration.summary.ModelSummary;

public record ModelResponse(UUID id, UUID providerId, String modelIdentifier, boolean enabled,
	OffsetDateTime createdAt, OffsetDateTime updatedAt) {

	public static ModelResponse from(ModelSummary s) {
		return new ModelResponse(s.id(), s.providerId(), s.modelIdentifier(), s.enabled(), s.createdAt(),
			s.updatedAt());
	}
}
