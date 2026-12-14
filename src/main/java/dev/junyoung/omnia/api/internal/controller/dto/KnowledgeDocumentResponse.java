package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import dev.junyoung.omnia.knowledge.read.DocumentListItem;

public record KnowledgeDocumentResponse(UUID id, String title, String summary, List<String> tags, int version,
	OffsetDateTime updatedAt) {

	public static KnowledgeDocumentResponse from(DocumentListItem item) {
		return new KnowledgeDocumentResponse(item.id(), item.title(), item.summary(), item.tags(), item.version(),
			item.updatedAt());
	}
}
