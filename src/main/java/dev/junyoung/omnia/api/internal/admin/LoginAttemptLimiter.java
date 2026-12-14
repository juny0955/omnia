package dev.junyoung.omnia.api.internal.admin;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/** 연속 실패가 한도에 닿으면 클라이언트별로 잠근다. 전역으로 잠그면 공격자가 관리자를 계속 막을 수 있다. */
@Component
@RequiredArgsConstructor
public class LoginAttemptLimiter {

	static final int MAX_FAILURES = 5;
	static final Duration LOCK_DURATION = Duration.ofMinutes(5);

	private record State(int failures, Instant lockedUntil) {
	}

	private final Map<String, State> states = new ConcurrentHashMap<>();
	private final Clock clock;

	public Duration remainingLock(String client) {
		State state = states.get(client);
		if (state == null || state.lockedUntil() == null) {
			return Duration.ZERO;
		}
		Duration remaining = Duration.between(clock.instant(), state.lockedUntil());
		return remaining.isPositive() ? remaining : Duration.ZERO;
	}

	public void recordFailure(String client) {
		Instant now = clock.instant();
		states.values().removeIf(s -> s.lockedUntil() != null && !s.lockedUntil().isAfter(now));
		states.compute(client, (key, state) -> {
			int failures = (state == null ? 0 : state.failures()) + 1;
			return failures >= MAX_FAILURES
				? new State(failures, now.plus(LOCK_DURATION))
				: new State(failures, null);
		});
	}

	public void recordSuccess(String client) {
		states.remove(client);
	}
}
