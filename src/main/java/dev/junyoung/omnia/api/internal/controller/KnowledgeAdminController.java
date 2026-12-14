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
import dev.junyoung.omnia.api.internal.controller.dto.KnowledgeTagResponse;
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

	@GetMapping("/stats")
	KnowledgeStats stats() {
		return knowledge.stats();
	}

	@GetMapping("/tags")
	List<KnowledgeTagResponse> listTags() {
		return knowledge.listTags().stream().map(KnowledgeTagResponse::from).toList();
	}
}
