package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import dev.junyoung.omnia.project.document.DocumentType;
import dev.junyoung.omnia.project.document.ProjectDocumentView;

public record ProjectDocumentDetailResponse(UUID id, UUID projectId, String title, String body, DocumentType type,
	int version, OffsetDateTime createdAt, OffsetDateTime updatedAt) {

	public static ProjectDocumentDetailResponse from(ProjectDocumentView d) {
		return new ProjectDocumentDetailResponse(d.id(), d.projectId(), d.title(), d.body(), d.type(), d.version(),
			d.createdAt(), d.updatedAt());
	}
}
