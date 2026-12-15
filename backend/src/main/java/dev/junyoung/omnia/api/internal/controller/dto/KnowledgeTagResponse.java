package dev.junyoung.omnia.api.internal.controller.dto;

import dev.junyoung.omnia.knowledge.read.TagCount;

public record KnowledgeTagResponse(String name, long documentCount) {

	public static KnowledgeTagResponse from(TagCount tag) {
		return new KnowledgeTagResponse(tag.name(), tag.documentCount());
	}
}
