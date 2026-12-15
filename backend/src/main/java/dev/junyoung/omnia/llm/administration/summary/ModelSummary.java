package dev.junyoung.omnia.llm.administration.summary;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ModelSummary(UUID id, UUID providerId, String modelIdentifier, boolean enabled,
	OffsetDateTime createdAt, OffsetDateTime updatedAt) {
}
