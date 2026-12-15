package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import dev.junyoung.omnia.runtime.administration.summary.TriggerSummary;

public record TriggerResponse(UUID id, UUID profileId, String type, boolean enabled, String cron, String zone,
	OffsetDateTime createdAt, OffsetDateTime updatedAt) {

	public static TriggerResponse from(TriggerSummary s) {
		return new TriggerResponse(s.id(), s.profileId(), s.type(), s.enabled(), s.cron(), s.zone(), s.createdAt(),
			s.updatedAt());
	}
}
