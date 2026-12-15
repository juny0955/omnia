package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;

import dev.junyoung.omnia.registry.AssetVersionContent;

public record PromptVersionDetailResponse(int version, String body, OffsetDateTime createdAt) {

	public static PromptVersionDetailResponse from(AssetVersionContent content) {
		return new PromptVersionDetailResponse(content.version(), content.body(), content.createdAt());
	}
}
