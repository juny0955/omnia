package dev.junyoung.omnia.knowledge.read;

/** tags는 문서가 하나 이상 달린 태그 수, recentlyUpdated는 최근 7일 안에 수정된 문서 수이다. */
public record KnowledgeStats(long documents, long tags, long recentlyUpdated) {
}
