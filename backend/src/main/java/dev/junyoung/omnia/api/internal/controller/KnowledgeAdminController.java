package dev.junyoung.omnia.api.internal.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.api.internal.controller.dto.KnowledgeDocumentDetailResponse;
import dev.junyoung.omnia.api.internal.controller.dto.KnowledgeDocumentResponse;
import dev.junyoung.omnia.api.internal.controller.dto.KnowledgeGraphResponse;
import dev.junyoung.omnia.api.internal.controller.dto.KnowledgeTagResponse;
import dev.junyoung.omnia.ingestion.query.InboxQuery;
import dev.junyoung.omnia.ingestion.query.TargetHistory;
import dev.junyoung.omnia.knowledge.DocumentNotFoundException;
import dev.junyoung.omnia.knowledge.read.DocumentListQuery;
import dev.junyoung.omnia.knowledge.read.KnowledgeReader;
import dev.junyoung.omnia.knowledge.read.KnowledgeStats;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/knowledge")
@RequiredArgsConstructor
class KnowledgeAdminController {

	private final KnowledgeReader knowledge;
	private final InboxQuery inbox;

	@GetMapping("/documents")
	List<KnowledgeDocumentResponse> list(@RequestParam(required = false) String q,
		@RequestParam(required = false) String tag, @RequestParam(required = false) Integer limit,
		@RequestParam(required = false) Integer offset) {
		return knowledge.list(new DocumentListQuery(q, tag, limit, offset)).stream()
			.map(KnowledgeDocumentResponse::from).toList();
	}

	@GetMapping("/documents/{documentId}")
	KnowledgeDocumentDetailResponse get(@PathVariable UUID documentId) {
		return knowledge.get(documentId).map(KnowledgeDocumentDetailResponse::from)
			.orElseThrow(() -> new DocumentNotFoundException(documentId));
	}

	@GetMapping("/documents/{documentId}/history")
	List<TargetHistory> history(@PathVariable UUID documentId) {
		if (knowledge.get(documentId).isEmpty()) {
			throw new DocumentNotFoundException(documentId);
		}
		return inbox.historyOf("knowledge", "document", documentId);
	}

	@GetMapping("/graph")
	KnowledgeGraphResponse graph() {
		return KnowledgeGraphResponse.from(knowledge.graph());
	}

	@GetMapping("/stats")
	KnowledgeStats stats() {
		return knowledge.stats();
	}

	@GetMapping("/tags")
	List<KnowledgeTagResponse> listTags() {
		return knowledge.listTags().stream().map(KnowledgeTagResponse::from).toList();
	}
}
