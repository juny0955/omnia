package dev.junyoung.omnia.curation.administration;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.UUID;

import org.springframework.scheduling.support.CronExpression;

public record UpdateMemoryCurationSetting(boolean enabled, UUID llmModelId, String cron, String zone, int timeoutSeconds) {
	public UpdateMemoryCurationSetting {
		if (enabled && llmModelId == null) throw new IllegalArgumentException("llmModelId is required to enable memory curation");
		if (timeoutSeconds <= 0) throw new IllegalArgumentException("timeoutSeconds must be positive");
		if (cron != null) {
			cron = cron.strip();
			if (cron.length() > 100 || !CronExpression.isValidExpression(cron))
				throw new IllegalArgumentException("cron must be a valid 6-field cron expression");
		}
		if (zone != null) {
			zone = zone.strip();
			if (zone.isEmpty() || zone.length() > 50) throw new IllegalArgumentException("zone must be a valid time zone id");
			try { ZoneId.of(zone); } catch (DateTimeException e) { throw new IllegalArgumentException("zone must be a valid time zone id"); }
		}
	}
}
