package dev.junyoung.omnia.api.internal.controller.dto;

import java.time.Instant;

public record LoginResponse(String token, Instant expiresAt) {

	@Override
	public String toString() {
		return "LoginResponse[token=***, expiresAt=" + expiresAt + "]";
	}
}
