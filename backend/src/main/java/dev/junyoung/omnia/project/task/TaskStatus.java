package dev.junyoung.omnia.project.task;

public enum TaskStatus {
	TODO,
	IN_PROGRESS,
	BLOCKED,
	DONE,
	CANCELLED;

	/** 같은 상태로의 전이는 변경이 아니므로 허용하지 않는다. DONE은 TODO로만 재개하고 CANCELLED는 끝이다. */
	public boolean canChangeTo(TaskStatus next) {
		return switch (this) {
			case TODO, IN_PROGRESS, BLOCKED -> next != this;
			case DONE -> next == TODO;
			case CANCELLED -> false;
		};
	}
}
