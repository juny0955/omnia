package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import dev.junyoung.omnia.project.document.DocumentType;
import dev.junyoung.omnia.project.document.ProjectDocumentSummary;

public record ProjectDocumentResponse(UUID id, UUID projectId, String title, DocumentType type, int version,
	OffsetDateTime updatedAt) {

	public static ProjectDocumentResponse from(ProjectDocumentSummary d) {
		return new ProjectDocumentResponse(d.id(), d.projectId(), d.title(), d.type(), d.version(), d.updatedAt());
	}
}
