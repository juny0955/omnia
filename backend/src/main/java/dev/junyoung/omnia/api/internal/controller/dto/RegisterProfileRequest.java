package dev.junyoung.omnia.api.internal.controller.dto;

import java.util.UUID;

/** enabled를 생략하면 활성으로 등록한다. */
public record RegisterProfileRequest(UUID agentId, String name, String kind, UUID llmModelId, UUID promptAssetId,
	Integer maxItemsPerRun, Integer itemTimeoutSeconds, Boolean enabled) {
}
