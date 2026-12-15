package dev.junyoung.omnia.agent.administration;

import java.time.OffsetDateTime;
import java.util.UUID;

public record TokenSummary(UUID credentialId, OffsetDateTime createdAt, OffsetDateTime expiresAt,
	OffsetDateTime revokedAt) {
}
