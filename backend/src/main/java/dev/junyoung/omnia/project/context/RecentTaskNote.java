package dev.junyoung.omnia.project.context;

import java.time.OffsetDateTime;
import java.util.UUID;

import dev.junyoung.omnia.project.note.NoteType;

public record RecentTaskNote(UUID id, UUID taskId, String taskTitle, UUID agentId, NoteType type, String body,
	OffsetDateTime createdAt) {
}
