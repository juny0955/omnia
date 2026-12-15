package dev.junyoung.omnia.project.document;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ProjectDocumentView(UUID id, UUID projectId, String title, String body, DocumentType type,
	int version, OffsetDateTime createdAt, OffsetDateTime updatedAt) {
}
