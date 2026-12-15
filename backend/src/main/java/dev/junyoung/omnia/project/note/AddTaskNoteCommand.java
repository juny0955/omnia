package dev.junyoung.omnia.project.note;

import java.util.UUID;

/** agentId가 null이면 사용자가 쓴 기록이다. */
public record AddTaskNoteCommand(UUID taskId, UUID agentId, NoteType type, String body) {

	public AddTaskNoteCommand {
		if (taskId == null) {
			throw new IllegalArgumentException("taskId must not be null");
		}
		if (type == null) {
			throw new IllegalArgumentException("type must not be null");
		}
		if (body == null || body.isBlank()) {
			throw new IllegalArgumentException("body must not be blank");
		}
	}
}
