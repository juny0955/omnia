package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import dev.junyoung.omnia.agent.administration.TokenSummary;

public record TokenResponse(UUID credentialId, OffsetDateTime createdAt, OffsetDateTime expiresAt,
	OffsetDateTime revokedAt) {

	public static TokenResponse from(TokenSummary token) {
		return new TokenResponse(token.credentialId(), token.createdAt(), token.expiresAt(), token.revokedAt());
	}
}
