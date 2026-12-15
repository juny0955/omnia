package dev.junyoung.omnia.runtime.administration.command;

import java.util.UUID;

public record UpdateScheduleCommand(UUID triggerId, String cron, String zone, boolean enabled) {

	public UpdateScheduleCommand {
		RuntimeRules.id(triggerId, "triggerId");
		cron = RuntimeRules.cron(cron);
		zone = RuntimeRules.zone(zone);
	}
}
