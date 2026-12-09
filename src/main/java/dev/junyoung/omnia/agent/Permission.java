package dev.junyoung.omnia.agent;

import java.util.Arrays;
import java.util.Optional;

import lombok.Getter;

@Getter
public enum Permission {
	INGESTION_SUBMIT("ingestion:submit"),
	INGESTION_PROCESS("ingestion:process");

	private final String value;

	Permission(String value) {
		this.value = value;
	}

	public static Optional<Permission> from(String value) {
		return Arrays.stream(values())
			.filter(p -> p.value.equals(value))
			.findFirst();
	}
}
