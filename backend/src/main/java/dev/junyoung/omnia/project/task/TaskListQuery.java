package dev.junyoung.omnia.project.task;

import java.util.UUID;

/** status와 parentId가 null이면 그 조건으로 거르지 않는다. */
public record TaskListQuery(UUID projectId, TaskStatus status, UUID parentId) {

	public TaskListQuery {
		if (projectId == null) {
			throw new IllegalArgumentException("projectId must not be null");
		}
	}
}
