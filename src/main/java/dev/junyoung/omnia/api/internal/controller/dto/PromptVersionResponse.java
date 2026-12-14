package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;

import dev.junyoung.omnia.registry.AssetVersionSummary;

public record PromptVersionResponse(int version, OffsetDateTime createdAt) {

	public static PromptVersionResponse from(AssetVersionSummary summary) {
		return new PromptVersionResponse(summary.version(), summary.createdAt());
	}
}
