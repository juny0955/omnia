package dev.junyoung.omnia.api.internal.controller.dto;

import java.util.UUID;

public record UpdateProfileRequest(String name, String kind, UUID llmModelId, UUID promptAssetId,
	Integer maxItemsPerRun, Integer itemTimeoutSeconds, Boolean enabled) {
}
