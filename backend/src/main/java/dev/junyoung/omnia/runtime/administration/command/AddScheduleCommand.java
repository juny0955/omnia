package dev.junyoung.omnia.runtime.administration.command;

import java.util.UUID;

public record AddScheduleCommand(UUID profileId, String cron, String zone, boolean enabled) {

	public AddScheduleCommand {
		RuntimeRules.id(profileId, "profileId");
		cron = RuntimeRules.cron(cron);
		zone = RuntimeRules.zone(zone);
	}
}
