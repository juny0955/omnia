package dev.junyoung.omnia.curation.administration;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.UUID;

import org.springframework.scheduling.support.CronExpression;

/** 설정 전체를 바꾼다. 켜려면 실행 주체가 있어야 하며, 내장 실행은 모델이, 외부 에이전트는 에이전트가 필요하다. */
public record UpdateSettingCommand(boolean enabled, UUID llmModelId, UUID agentId, String cron, String zone,
	int maxItemsPerRun, int itemTimeoutSeconds) {

	private static final int CRON_MAX = 100;
	private static final int ZONE_MAX = 50;

	public UpdateSettingCommand {
		if (cron != null) {
			cron = cron.strip();
			if (cron.isEmpty() || cron.length() > CRON_MAX || !CronExpression.isValidExpression(cron))
				throw new IllegalArgumentException("cron must be a valid 6-field cron expression");
		}
		if (zone != null) {
			if (zone.isBlank() || zone.strip().length() > ZONE_MAX)
				throw new IllegalArgumentException("zone must not be blank");
			zone = zone.strip();
			try {
				ZoneId.of(zone);
			} catch (DateTimeException e) {
				throw new IllegalArgumentException("zone must be a valid time zone id");
			}
		}
		if (maxItemsPerRun <= 0)
			throw new IllegalArgumentException("maxItemsPerRun must be positive");
		if (itemTimeoutSeconds <= 0)
			throw new IllegalArgumentException("itemTimeoutSeconds must be positive");
		if (enabled && llmModelId == null && agentId == null)
			throw new IllegalArgumentException("llmModelId or agentId is required to enable curation");
	}
}
