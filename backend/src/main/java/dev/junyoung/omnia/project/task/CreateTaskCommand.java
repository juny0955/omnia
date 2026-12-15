package dev.junyoung.omnia.project.task;

import java.util.UUID;

/** parentId는 같은 프로젝트의 작업이어야 한다. agentId가 null이면 사용자가 만든 작업이다. */
public record CreateTaskCommand(
	UUID projectId,
	UUID parentId,
	String title,
	String description,
	TaskPriority priority,
	UUID agentId
) {

	public CreateTaskCommand {
		if (projectId == null) {
			throw new IllegalArgumentException("projectId must not be null");
		}
		title = TaskRules.title(title);
		description = description == null ? "" : description;
		priority = priority == null ? TaskPriority.MEDIUM : priority;
	}
}
