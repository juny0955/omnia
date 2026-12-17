package dev.junyoung.omnia.mcp.internal.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("판단 호출량 제한기")
class DecisionRateLimiterTests {

	static class MutableClock extends Clock {

		Instant now = Instant.parse("2026-12-15T00:00:00Z");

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

		void advance(long seconds) {
			now = now.plusSeconds(seconds);
		}
	}

	MutableClock clock = new MutableClock();
	dev.junyoung.omnia.decision.settings.DecisionSettings settings = mock(dev.junyoung.omnia.decision.settings.DecisionSettings.class);
	DecisionRateLimiter limiter = new DecisionRateLimiter(settings, clock);

	@org.junit.jupiter.api.BeforeEach
	void setUp() {
		when(settings.toolCallsPerMinute()).thenReturn(3);
	}
	UUID agent = UUID.randomUUID();

	@Test
	@DisplayName("한도까지는 바로 통과하고 넘으면 다시 부를 수 있을 때까지의 시간을 돌려준다")
	void limitsCallsInWindow() {
		assertThat(limiter.acquire(agent)).isZero();
		clock.advance(10);
		assertThat(limiter.acquire(agent)).isZero();
		assertThat(limiter.acquire(agent)).isZero();

		clock.advance(10);
		assertThat(limiter.acquire(agent)).isEqualTo(Duration.ofSeconds(40));
	}

	@Test
	@DisplayName("에이전트마다 따로 센다")
	void countsPerAgent() {
		for (int i = 0; i < 3; i++) {
			limiter.acquire(agent);
		}

		assertThat(limiter.acquire(agent)).isPositive();
		assertThat(limiter.acquire(UUID.randomUUID())).isZero();
	}

	@Test
	@DisplayName("1분이 지나면 오래된 호출부터 빠져 다시 통과한다")
	void windowSlides() {
		limiter.acquire(agent);
		clock.advance(30);
		limiter.acquire(agent);
		limiter.acquire(agent);

		clock.advance(29);
		assertThat(limiter.acquire(agent)).isEqualTo(Duration.ofSeconds(1));

		clock.advance(1);
		assertThat(limiter.acquire(agent)).isZero();
		assertThat(limiter.acquire(agent)).isPositive();
	}

	@Test
	@DisplayName("거부된 호출은 세지 않는다")
	void rejectedCallsAreNotCounted() {
		for (int i = 0; i < 3; i++) {
			limiter.acquire(agent);
		}
		for (int i = 0; i < 10; i++) {
			assertThat(limiter.acquire(agent)).isPositive();
		}

		clock.advance(60);

		assertThat(limiter.acquire(agent)).isZero();
		assertThat(limiter.acquire(agent)).isZero();
		assertThat(limiter.acquire(agent)).isZero();
		assertThat(limiter.acquire(agent)).isPositive();
	}
}
