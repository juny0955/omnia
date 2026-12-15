package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import dev.junyoung.omnia.project.task.TaskPriority;
import dev.junyoung.omnia.project.task.TaskStatus;
import dev.junyoung.omnia.project.task.TaskView;

public record TaskResponse(UUID id, UUID projectId, UUID parentId, String title, String description,
	TaskStatus status, TaskPriority priority, UUID createdByAgentId, int version, OffsetDateTime createdAt,
	OffsetDateTime updatedAt) {

	public static TaskResponse from(TaskView t) {
		return new TaskResponse(t.id(), t.projectId(), t.parentId(), t.title(), t.description(), t.status(),
			t.priority(), t.createdByAgentId(), t.version(), t.createdAt(), t.updatedAt());
	}
}
