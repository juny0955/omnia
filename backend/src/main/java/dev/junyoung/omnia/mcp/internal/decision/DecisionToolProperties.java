package dev.junyoung.omnia.mcp.internal.decision;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 판단 도구의 운영 값. 지정하지 않으면 기본값을 쓰고, 0 이하의 값은 거부한다.
 *
 * @param callsPerMinute 에이전트 하나가 1분 안에 부를 수 있는 판단 호출 수
 */
@ConfigurationProperties("omnia.mcp.decision")
public record DecisionToolProperties(Integer callsPerMinute) {

	public static final int DEFAULT_CALLS_PER_MINUTE = 30;

	public DecisionToolProperties {
		callsPerMinute = callsPerMinute == null ? DEFAULT_CALLS_PER_MINUTE : callsPerMinute;
		if (callsPerMinute <= 0)
			throw new IllegalArgumentException("calls-per-minute must be positive: " + callsPerMinute);
	}

	public static DecisionToolProperties defaults() {
		return new DecisionToolProperties(null);
	}
}
