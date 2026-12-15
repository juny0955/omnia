package dev.junyoung.omnia.project.task;

import java.time.OffsetDateTime;
import java.util.UUID;

public record TaskView(
	UUID id,
	UUID projectId,
	UUID parentId,
	String title,
	String description,
	TaskStatus status,
	TaskPriority priority,
	UUID createdByAgentId,
	int version,
	OffsetDateTime createdAt,
	OffsetDateTime updatedAt
) {
}
