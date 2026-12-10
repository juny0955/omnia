package dev.junyoung.omnia.api.internal.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("관리자 토큰 저장소")
class AdminTokenStoreTests {

	private static final Duration TTL = Duration.ofHours(1);

	private final MutableClock clock = new MutableClock(Instant.parse("2026-12-10T00:00:00Z"));
	private final AdminTokenStore store = new AdminTokenStore(clock, TTL);

	@Test
	@DisplayName("발급한 토큰은 adm_ 접두사를 갖고 유효하다")
	void issuedTokenIsValid() {
		AdminToken issued = store.issue();

		assertThat(issued.token()).startsWith("adm_");
		assertThat(issued.expiresAt()).isEqualTo(clock.instant().plus(TTL));
		assertThat(store.isValid(issued.token())).isTrue();
	}

	@Test
	@DisplayName("발급하지 않은 토큰과 null은 유효하지 않다")
	void unknownTokenIsInvalid() {
		assertThat(store.isValid("adm_unknown")).isFalse();
		assertThat(store.isValid(null)).isFalse();
	}

	@Test
	@DisplayName("유효 시간이 지나면 만료된다")
	void expiresAfterTtl() {
		AdminToken issued = store.issue();

		clock.advance(TTL.minusSeconds(1));
		assertThat(store.isValid(issued.token())).isTrue();

		clock.advance(Duration.ofSeconds(1));
		assertThat(store.isValid(issued.token())).isFalse();
	}

	@Test
	@DisplayName("폐기한 토큰은 유효하지 않고 다른 토큰은 유지된다")
	void revokesOnlyTarget() {
		AdminToken first = store.issue();
		AdminToken second = store.issue();

		store.revoke(first.token());

		assertThat(store.isValid(first.token())).isFalse();
		assertThat(store.isValid(second.token())).isTrue();
	}

	@Test
	@DisplayName("발급할 때마다 다른 토큰을 만든다")
	void issuesDistinctTokens() {
		assertThat(store.issue().token()).isNotEqualTo(store.issue().token());
	}

	@Test
	@DisplayName("toString에 평문 토큰이 노출되지 않는다")
	void hidesTokenInToString() {
		AdminToken issued = store.issue();

		assertThat(issued.toString()).doesNotContain(issued.token());
	}

	private static class MutableClock extends Clock {

		private Instant now;

		MutableClock(Instant now) {
			this.now = now;
		}

		void advance(Duration duration) {
			now = now.plus(duration);
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now;
		}
	}
}
