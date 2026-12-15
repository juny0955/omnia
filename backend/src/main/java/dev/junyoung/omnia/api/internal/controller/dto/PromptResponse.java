package dev.junyoung.omnia.api.internal.controller.dto;

import java.util.UUID;

import dev.junyoung.omnia.registry.AssetSummary;

public record PromptResponse(UUID id, String name, String description, int version) {

	public static PromptResponse from(AssetSummary summary) {
		return new PromptResponse(summary.id(), summary.name(), summary.description(), summary.version());
	}
}
