package dev.junyoung.omnia.project.task;

import java.util.UUID;

/**
 * 작업 수정 요청. null인 필드는 바꾸지 않는다. parentId는 null을 "바꾸지 않음"으로 쓰므로
 * 최상위로 옮기려면 detachFromParent를 true로 준다.
 * expectedVersion은 호출자가 마지막으로 본 version이며, 맞지 않으면 수정하지 않고 충돌로 처리한다.
 */
public record UpdateTaskCommand(
	UUID id,
	int expectedVersion,
	String title,
	String description,
	TaskStatus status,
	TaskPriority priority,
	UUID parentId,
	boolean detachFromParent,
	UUID agentId
) {

	public UpdateTaskCommand {
		if (id == null) {
			throw new IllegalArgumentException("id must not be null");
		}
		if (parentId != null && detachFromParent) {
			throw new IllegalArgumentException("parentId and detachFromParent are mutually exclusive");
		}
		if (title == null && description == null && status == null && priority == null
			&& parentId == null && !detachFromParent) {
			throw new IllegalArgumentException("at least one field must be provided");
		}
		title = title == null ? null : TaskRules.title(title);
	}
}
