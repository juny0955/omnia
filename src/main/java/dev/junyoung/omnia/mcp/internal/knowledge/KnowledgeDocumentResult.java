package dev.junyoung.omnia.mcp.internal.knowledge;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.junyoung.omnia.knowledge.read.DocumentDetail;
import dev.junyoung.omnia.knowledge.read.DocumentLinkView;

/** knowledge_get 도구의 출력. version은 이후 수정의 기준값이다. */
public record KnowledgeDocumentResult(
	UUID id,
	String title,
	String summary,
	String body,
	int bodyLength,
	List<String> tags,
	Map<String, Object> metadata,
	int version,
	OffsetDateTime createdAt,
	OffsetDateTime updatedAt,
	List<DocumentLinkView> links
) {

	static KnowledgeDocumentResult from(DocumentDetail detail) {
		return new KnowledgeDocumentResult(
			detail.id(), detail.title(), detail.summary(), detail.body(), detail.bodyLength(),
			detail.tags(), detail.metadata(), detail.version(),
			detail.createdAt(), detail.updatedAt(), detail.links());
	}
}
