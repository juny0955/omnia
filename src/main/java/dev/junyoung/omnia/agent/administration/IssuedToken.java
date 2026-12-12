package dev.junyoung.omnia.agent.administration;

import java.time.OffsetDateTime;
import java.util.UUID;

/** 평문 토큰은 발급 시 한 번만 볼 수 있어서 로그에 남지 않도록 toString에서 가린다. */
public record IssuedToken(UUID credentialId, String token, OffsetDateTime expiresAt) {

	@Override
	public String toString() {
		return "IssuedToken[credentialId=" + credentialId + ", token=***, expiresAt=" + expiresAt + "]";
	}
}
