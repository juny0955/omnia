package dev.junyoung.omnia.knowledge.read;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import dev.junyoung.omnia.knowledge.LinkRelation;

/** 지식 문서 전체와 문서 사이의 링크. 링크는 저장된 방향(from → to) 그대로다. */
public record KnowledgeGraph(List<Node> nodes, List<Edge> links) {

	public record Node(UUID id, String title, List<String> tags, OffsetDateTime updatedAt) {
	}

	public record Edge(UUID source, UUID target, LinkRelation relation) {
	}
}
