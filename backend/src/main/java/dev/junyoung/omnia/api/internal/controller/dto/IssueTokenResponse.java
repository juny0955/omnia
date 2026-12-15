package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record IssueTokenResponse(UUID credentialId, String token, OffsetDateTime expiresAt) {

	@Override
	public String toString() {
		return "IssueTokenResponse[credentialId=" + credentialId + ", token=***, expiresAt=" + expiresAt + "]";
	}
}
