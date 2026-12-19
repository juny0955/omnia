package dev.junyoung.omnia.agent;

import java.util.Arrays;
import java.util.Optional;

import lombok.Getter;

@Getter
public enum Permission {
	INGESTION_SUBMIT("ingestion:submit"),
	CURATION_PROCESS("curation:process"),
	KNOWLEDGE_READ("knowledge:read"),
	DECISION_EVALUATE("decision:evaluate"),
	PROJECT_READ("project:read"),
	PROJECT_TASK_WRITE("project:task:write"),
	MEMORY_READ("memory:read"),
	MEMORY_OBSERVE("memory:observe"),
	MEMORY_REVIEW("memory:review");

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
