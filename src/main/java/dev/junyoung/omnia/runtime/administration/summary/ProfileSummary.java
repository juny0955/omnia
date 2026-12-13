package dev.junyoung.omnia.runtime.administration.summary;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ProfileSummary(UUID id, UUID agentId, String name, String kind, UUID llmModelId, UUID promptAssetId,
	int maxItemsPerRun, int itemTimeoutSeconds, boolean enabled, OffsetDateTime createdAt, OffsetDateTime updatedAt) {
}
