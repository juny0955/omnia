package dev.junyoung.omnia.mcp.internal.project;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonInclude;

import dev.junyoung.omnia.project.note.NoteType;
import dev.junyoung.omnia.project.note.TaskNoteView;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record TaskNoteResult(UUID id, UUID taskId, @Nullable UUID agentId, NoteType type, String body,
	OffsetDateTime createdAt) {

	static TaskNoteResult from(TaskNoteView note) {
		return new TaskNoteResult(note.id(), note.taskId(), note.agentId(), note.type(), note.body(), note.createdAt());
	}
}
