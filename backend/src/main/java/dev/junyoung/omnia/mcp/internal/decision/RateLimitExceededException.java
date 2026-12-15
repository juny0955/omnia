package dev.junyoung.omnia.mcp.internal.decision;

import java.time.Duration;

public class RateLimitExceededException extends RuntimeException {

	public RateLimitExceededException(Duration retryAfter) {
		super("판단 호출량 제한을 넘었다. " + Math.max(1, (retryAfter.toMillis() + 999) / 1000) + "초 뒤에 다시 시도한다");
	}
}
