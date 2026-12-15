package dev.junyoung.omnia.mcp.internal.prompt;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonInclude;

import dev.junyoung.omnia.registry.AssetSummary;

/** 프롬프트 목록의 한 항목. 설명이 없으면 description이 빠진다. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PromptInfo(String name, @Nullable String description, int version) {

	static PromptInfo from(AssetSummary summary) {
		return new PromptInfo(summary.name(), summary.description(), summary.version());
	}
}
