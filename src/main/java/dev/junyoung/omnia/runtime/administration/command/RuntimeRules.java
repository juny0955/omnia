package dev.junyoung.omnia.runtime.administration.command;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.UUID;

import org.springframework.scheduling.support.CronExpression;

final class RuntimeRules {

	static final int NAME_MAX = 100;
	static final int KIND_MAX = 30;
	static final int CRON_MAX = 100;
	static final int ZONE_MAX = 50;

	private RuntimeRules() {
	}

	static String name(String name) {
		return required(name, "name", NAME_MAX);
	}

	static String kind(String kind) {
		return required(kind, "kind", KIND_MAX);
	}

	static UUID id(UUID id, String field) {
		if (id == null)
			throw new IllegalArgumentException(field + " must not be null");
		return id;
	}

	static int positive(int value, String field) {
		if (value <= 0)
			throw new IllegalArgumentException(field + " must be positive");
		return value;
	}

	static String cron(String cron) {
		String trimmed = required(cron, "cron", CRON_MAX);
		if (!CronExpression.isValidExpression(trimmed))
			throw new IllegalArgumentException("cron must be a valid 6-field cron expression");
		return trimmed;
	}

	static String zone(String zone) {
		String trimmed = required(zone, "zone", ZONE_MAX);
		try {
			ZoneId.of(trimmed);
		} catch (DateTimeException e) {
			throw new IllegalArgumentException("zone must be a valid time zone id");
		}
		return trimmed;
	}

	private static String required(String value, String field, int max) {
		if (value == null || value.isBlank())
			throw new IllegalArgumentException(field + " must not be blank");
		String trimmed = value.strip();
		if (trimmed.length() > max)
			throw new IllegalArgumentException(field + " must be at most " + max + " characters");
		return trimmed;
	}
}
