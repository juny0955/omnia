package dev.junyoung.omnia.project.note;

import java.time.OffsetDateTime;
import java.util.UUID;

public record TaskNoteView(UUID id, UUID taskId, UUID agentId, NoteType type, String body,
	OffsetDateTime createdAt) {
}
