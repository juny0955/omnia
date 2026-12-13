package dev.junyoung.omnia.runtime.internal.model;

import java.util.UUID;

public record ProfileConfig(UUID id, UUID agentId, String name, String kind, UUID llmModelId, UUID promptAssetId,
	int maxItemsPerRun, int itemTimeoutSeconds, boolean enabled) {
}
