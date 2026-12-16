package dev.junyoung.omnia.mcp.internal.project;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonInclude;

import dev.junyoung.omnia.project.task.TaskPriority;
import dev.junyoung.omnia.project.task.TaskStatus;
import dev.junyoung.omnia.project.task.TaskView;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record TaskResult(
	UUID id,
	UUID projectId,
	@Nullable UUID parentId,
	String title,
	String description,
	TaskStatus status,
	TaskPriority priority,
	@Nullable UUID createdByAgentId,
	int version,
	OffsetDateTime createdAt,
	OffsetDateTime updatedAt
) {

	static TaskResult from(TaskView task) {
		return new TaskResult(task.id(), task.projectId(), task.parentId(), task.title(), task.description(),
			task.status(), task.priority(), task.createdByAgentId(), task.version(), task.createdAt(), task.updatedAt());
	}
}
