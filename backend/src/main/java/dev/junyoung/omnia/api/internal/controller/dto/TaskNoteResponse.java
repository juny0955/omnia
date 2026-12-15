package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import dev.junyoung.omnia.project.note.NoteType;
import dev.junyoung.omnia.project.note.TaskNoteView;

public record TaskNoteResponse(UUID id, UUID taskId, UUID agentId, NoteType type, String body,
	OffsetDateTime createdAt) {

	public static TaskNoteResponse from(TaskNoteView n) {
		return new TaskNoteResponse(n.id(), n.taskId(), n.agentId(), n.type(), n.body(), n.createdAt());
	}
}
