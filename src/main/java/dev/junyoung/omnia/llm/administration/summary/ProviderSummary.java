package dev.junyoung.omnia.llm.administration.summary;

import java.time.OffsetDateTime;
import java.util.UUID;

import dev.junyoung.omnia.llm.ApiType;

/** maskedApiKey는 키 끝 4자리만 보이며, 복호화할 수 없으면 null이다. */
public record ProviderSummary(UUID id, String name, ApiType apiType, String baseUrl, String maskedApiKey,
	boolean enabled, OffsetDateTime createdAt, OffsetDateTime updatedAt) {
}
