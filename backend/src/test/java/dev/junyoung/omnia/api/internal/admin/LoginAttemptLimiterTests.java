package dev.junyoung.omnia.api.internal.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("로그인 시도 제한")
class LoginAttemptLimiterTests {

	private final MutableClock clock = new MutableClock(Instant.parse("2026-12-10T00:00:00Z"));
	private final LoginAttemptLimiter limiter = new LoginAttemptLimiter(clock);

	@Test
	@DisplayName("실패 횟수가 한도 미만이면 잠기지 않는다")
	void notLockedBelowLimit() {
		for (int i = 0; i < LoginAttemptLimiter.MAX_FAILURES - 1; i++) {
			limiter.recordFailure("a");
		}

		assertThat(limiter.remainingLock("a")).isZero();
	}

	@Test
	@DisplayName("연속 실패가 한도에 닿으면 잠긴다")
	void locksAtLimit() {
		for (int i = 0; i < LoginAttemptLimiter.MAX_FAILURES; i++) {
			limiter.recordFailure("a");
		}

		assertThat(limiter.remainingLock("a")).isEqualTo(LoginAttemptLimiter.LOCK_DURATION);
	}

	@Test
	@DisplayName("잠금 시간이 지나면 풀리고 실패 횟수도 처음부터 센다")
	void unlocksAfterDuration() {
		for (int i = 0; i < LoginAttemptLimiter.MAX_FAILURES; i++) {
			limiter.recordFailure("a");
		}

		clock.advance(LoginAttemptLimiter.LOCK_DURATION);
		assertThat(limiter.remainingLock("a")).isZero();

		limiter.recordFailure("a");
		assertThat(limiter.remainingLock("a")).isZero();
	}

	@Test
	@DisplayName("성공하면 실패 횟수를 초기화한다")
	void successResetsFailures() {
		for (int i = 0; i < LoginAttemptLimiter.MAX_FAILURES - 1; i++) {
			limiter.recordFailure("a");
		}
		limiter.recordSuccess("a");
		limiter.recordFailure("a");

		assertThat(limiter.remainingLock("a")).isZero();
	}

	@Test
	@DisplayName("클라이언트마다 따로 센다")
	void tracksClientsSeparately() {
		for (int i = 0; i < LoginAttemptLimiter.MAX_FAILURES; i++) {
			limiter.recordFailure("a");
		}

		assertThat(limiter.remainingLock("a")).isPositive();
		assertThat(limiter.remainingLock("b")).isZero();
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
