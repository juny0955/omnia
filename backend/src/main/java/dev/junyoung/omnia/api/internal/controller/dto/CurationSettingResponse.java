package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import dev.junyoung.omnia.curation.administration.CurationSetting;

public record CurationSettingResponse(boolean enabled, UUID llmModelId, UUID agentId, String cron, String zone,
	int maxItemsPerRun, int itemTimeoutSeconds, OffsetDateTime updatedAt) {

	public static CurationSettingResponse from(CurationSetting s) {
		return new CurationSettingResponse(s.enabled(), s.llmModelId(), s.agentId(), s.cron(), s.zone(),
			s.maxItemsPerRun(), s.itemTimeoutSeconds(), s.updatedAt());
	}
}
