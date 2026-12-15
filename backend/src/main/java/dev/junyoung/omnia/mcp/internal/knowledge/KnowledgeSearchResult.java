package dev.junyoung.omnia.mcp.internal.knowledge;

import java.util.List;

import dev.junyoung.omnia.knowledge.read.DocumentSummary;

/** knowledge_search 도구의 출력. 본문은 없고 knowledge_get으로 읽는다. */
public record KnowledgeSearchResult(List<DocumentSummary> documents) {
}
