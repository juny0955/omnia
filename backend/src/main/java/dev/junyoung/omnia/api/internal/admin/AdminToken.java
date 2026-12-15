package dev.junyoung.omnia.api.internal.admin;

import java.time.Instant;

/** 평문은 로그인 응답으로 한 번만 나가므로 toString에서 가린다. */
public record AdminToken(String token, Instant expiresAt) {

	@Override
	public String toString() {
		return "AdminToken[token=***, expiresAt=" + expiresAt + "]";
	}
}
