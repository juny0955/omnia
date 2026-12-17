package dev.junyoung.omnia.mcp.internal.decision;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import dev.junyoung.omnia.decision.settings.DecisionSettings;

/** 판단 키는 모든 에이전트가 함께 쓰므로, 에이전트 하나가 독점하지 못하게 최근 1분의 호출 수를 센다. */
@Component
@RequiredArgsConstructor
public class DecisionRateLimiter {

	private static final Duration WINDOW = Duration.ofMinutes(1);

	private final Map<UUID, Deque<Instant>> calls = new ConcurrentHashMap<>();
	private final DecisionSettings settings;
	private final Clock clock;

	/** 호출해도 되면 호출로 세고 Duration.ZERO를, 한도를 넘으면 세지 않고 다시 부를 수 있을 때까지의 시간을 돌려준다. */
	public Duration acquire(UUID agentId) {
		Instant now = clock.instant();
		Duration[] wait = {Duration.ZERO};
		calls.compute(agentId, (id, times) -> {
			Deque<Instant> window = times == null ? new ArrayDeque<>() : times;
			while (!window.isEmpty() && !window.peekFirst().isAfter(now.minus(WINDOW)))
				window.pollFirst();
			if (window.size() >= settings.toolCallsPerMinute())
				wait[0] = Duration.between(now, window.peekFirst().plus(WINDOW));
			else
				window.addLast(now);
			return window;
		});
		return wait[0];
	}
}
