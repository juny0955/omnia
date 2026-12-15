package dev.junyoung.omnia.runtime.internal.model;

import java.util.UUID;

public record ScheduledTrigger(UUID triggerId, UUID profileId, String cron, String zone) {
}
