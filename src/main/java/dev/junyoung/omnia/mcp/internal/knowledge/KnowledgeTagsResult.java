package dev.junyoung.omnia.mcp.internal.knowledge;

import java.util.List;

import dev.junyoung.omnia.knowledge.read.TagCount;

/** knowledge_tags 도구의 출력. */
public record KnowledgeTagsResult(List<TagCount> tags) {
}
