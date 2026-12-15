package dev.junyoung.omnia.project;

import java.util.UUID;

public class TaskNotFoundException extends RuntimeException {

	public TaskNotFoundException(UUID id) {
		super("unknown task: " + id);
	}
}
