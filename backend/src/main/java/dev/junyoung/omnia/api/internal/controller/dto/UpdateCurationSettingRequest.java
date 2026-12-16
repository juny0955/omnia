package dev.junyoung.omnia.api.internal.controller.dto;

import java.util.UUID;

public record UpdateCurationSettingRequest(Boolean enabled, UUID llmModelId, UUID agentId, String cron, String zone,
	Integer maxItemsPerRun, Integer itemTimeoutSeconds) {
}
