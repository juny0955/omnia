package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.junyoung.omnia.knowledge.read.DocumentDetail;
import dev.junyoung.omnia.knowledge.read.DocumentLinkView;

public record KnowledgeDocumentDetailResponse(UUID id, String title, String summary, List<String> tags, int version,
	OffsetDateTime updatedAt, String body, Map<String, Object> metadata, List<DocumentLinkView> links) {

	public static KnowledgeDocumentDetailResponse from(DocumentDetail d) {
		return new KnowledgeDocumentDetailResponse(d.id(), d.title(), d.summary(), d.tags(), d.version(),
			d.updatedAt(), d.body(), d.metadata(), d.links());
	}
}
