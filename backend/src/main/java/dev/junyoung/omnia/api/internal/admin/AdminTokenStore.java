package dev.junyoung.omnia.api.internal.admin;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 단일 인스턴스·단일 관리자 전제라 DB 없이 메모리에만 둔다. 재시작하면 모두 만료된다. */
@Component
public class AdminTokenStore {

	public static final String PREFIX = "adm_";
	private static final int TOKEN_BYTES = 32;
	private static final SecureRandom RANDOM = new SecureRandom();

	private final Map<String, Instant> expiryByToken = new ConcurrentHashMap<>();
	private final Clock clock;
	private final Duration ttl;

	AdminTokenStore(Clock clock, @Value("${omnia.admin.token-ttl:1h}") Duration ttl) {
		this.clock = clock;
		this.ttl = ttl;
	}

	public AdminToken issue() {
		Instant now = clock.instant();
		expiryByToken.values().removeIf(expiresAt -> !expiresAt.isAfter(now));

		byte[] bytes = new byte[TOKEN_BYTES];
		RANDOM.nextBytes(bytes);
		String token = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		Instant expiresAt = now.plus(ttl);
		expiryByToken.put(token, expiresAt);
		return new AdminToken(token, expiresAt);
	}

	public boolean isValid(String token) {
		if (token == null) {
			return false;
		}
		Instant expiresAt = expiryByToken.get(token);
		return expiresAt != null && expiresAt.isAfter(clock.instant());
	}

	void revoke(String token) {
		if (token != null) {
			expiryByToken.remove(token);
		}
	}
}
