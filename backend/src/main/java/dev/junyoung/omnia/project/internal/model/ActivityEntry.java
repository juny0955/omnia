package dev.junyoung.omnia.project.internal.model;

import java.util.Map;
import java.util.UUID;

public record ActivityEntry(
	UUID projectId,
	ActivitySubject subjectType,
	UUID subjectId,
	String action,
	UUID agentId,
	Map<String, Object> payload
) {

	public ActivityEntry {
		if (projectId == null || subjectType == null || subjectId == null) {
			throw new IllegalArgumentException("projectId, subjectType, subjectId must not be null");
		}
		if (action == null || action.isBlank()) {
			throw new IllegalArgumentException("action must not be blank");
		}
		payload = payload == null ? Map.of() : Map.copyOf(payload);
	}
}
