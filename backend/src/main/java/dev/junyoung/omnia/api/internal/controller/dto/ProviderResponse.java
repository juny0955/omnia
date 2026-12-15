package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import dev.junyoung.omnia.llm.ApiType;
import dev.junyoung.omnia.llm.administration.summary.ProviderSummary;

public record ProviderResponse(UUID id, String name, ApiType apiType, String baseUrl, String maskedApiKey,
	boolean enabled, OffsetDateTime createdAt, OffsetDateTime updatedAt) {

	public static ProviderResponse from(ProviderSummary s) {
		return new ProviderResponse(s.id(), s.name(), s.apiType(), s.baseUrl(), s.maskedApiKey(), s.enabled(),
			s.createdAt(), s.updatedAt());
	}
}
