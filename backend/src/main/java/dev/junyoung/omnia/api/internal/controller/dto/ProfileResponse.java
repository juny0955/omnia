package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import dev.junyoung.omnia.runtime.administration.summary.ProfileSummary;

public record ProfileResponse(UUID id, UUID agentId, String name, String kind, UUID llmModelId, UUID promptAssetId,
	int maxItemsPerRun, int itemTimeoutSeconds, boolean enabled, OffsetDateTime createdAt, OffsetDateTime updatedAt) {

	public static ProfileResponse from(ProfileSummary s) {
		return new ProfileResponse(s.id(), s.agentId(), s.name(), s.kind(), s.llmModelId(), s.promptAssetId(),
			s.maxItemsPerRun(), s.itemTimeoutSeconds(), s.enabled(), s.createdAt(), s.updatedAt());
	}
}
