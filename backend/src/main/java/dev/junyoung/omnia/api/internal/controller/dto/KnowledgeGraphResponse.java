package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.junyoung.omnia.knowledge.LinkRelation;
import dev.junyoung.omnia.knowledge.read.KnowledgeGraph;

public record KnowledgeGraphResponse(List<Node> nodes, List<Link> links) {

	public record Node(UUID id, String title, List<String> tags, OffsetDateTime updatedAt, int linkCount) {
	}

	public record Link(UUID source, UUID target, LinkRelation relation) {
	}

	public static KnowledgeGraphResponse from(KnowledgeGraph graph) {
		Map<UUID, Integer> counts = new HashMap<>();
		graph.links().forEach(l -> {
			counts.merge(l.source(), 1, Integer::sum);
			counts.merge(l.target(), 1, Integer::sum);
		});
		return new KnowledgeGraphResponse(
			graph.nodes().stream()
				.map(n -> new Node(n.id(), n.title(), n.tags(), n.updatedAt(), counts.getOrDefault(n.id(), 0)))
				.toList(),
			graph.links().stream().map(l -> new Link(l.source(), l.target(), l.relation())).toList());
	}
}
