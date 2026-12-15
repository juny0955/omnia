package dev.junyoung.omnia.project.task;

import java.util.UUID;

public class TaskVersionConflictException extends RuntimeException {

	public TaskVersionConflictException(UUID id, int expectedVersion) {
		super("task " + id + " was changed since version " + expectedVersion);
	}
}
