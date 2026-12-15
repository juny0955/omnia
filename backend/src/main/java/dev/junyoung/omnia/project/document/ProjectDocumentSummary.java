package dev.junyoung.omnia.project.document;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ProjectDocumentSummary(UUID id, UUID projectId, String title, DocumentType type, int version,
	OffsetDateTime updatedAt) {
}
