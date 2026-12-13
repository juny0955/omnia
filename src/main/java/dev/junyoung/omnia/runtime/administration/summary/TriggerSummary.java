package dev.junyoung.omnia.runtime.administration.summary;

import java.time.OffsetDateTime;
import java.util.UUID;

/** 현재 트리거 종류는 스케줄뿐이라 cron과 zone이 항상 채워진다. */
public record TriggerSummary(UUID id, UUID profileId, String type, boolean enabled, String cron, String zone,
	OffsetDateTime createdAt, OffsetDateTime updatedAt) {
}
