package dev.junyoung.omnia.api.internal.controller.dto;

public record UpdateScheduleRequest(String cron, String zone, Boolean enabled) {
}
