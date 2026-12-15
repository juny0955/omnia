package dev.junyoung.omnia.mcp.internal.decision;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 판단 도구의 운영 값. 지정하지 않으면 기본값을 쓰고, 0 이하의 값은 거부한다.
 *
 * @param callsPerMinute 에이전트 하나가 1분 안에 부를 수 있는 판단 호출 수
 * @param maxStateChars 판단할 텍스트의 최대 글자 수
 * @param maxTextChars 질문, 기준, 선택지, 단계 설명 각각의 최대 글자 수
 * @param maxOptions 선택지나 단계의 최대 개수
 */
@ConfigurationProperties("omnia.mcp.decision")
public record DecisionToolProperties(Integer callsPerMinute, Integer maxStateChars, Integer maxTextChars,
	Integer maxOptions) {

	public static final int DEFAULT_CALLS_PER_MINUTE = 30;
	public static final int DEFAULT_MAX_STATE_CHARS = 20_000;
	public static final int DEFAULT_MAX_TEXT_CHARS = 2_000;
	public static final int DEFAULT_MAX_OPTIONS = 20;

	public DecisionToolProperties {
		callsPerMinute = positive(callsPerMinute, DEFAULT_CALLS_PER_MINUTE, "calls-per-minute");
		maxStateChars = positive(maxStateChars, DEFAULT_MAX_STATE_CHARS, "max-state-chars");
		maxTextChars = positive(maxTextChars, DEFAULT_MAX_TEXT_CHARS, "max-text-chars");
		maxOptions = positive(maxOptions, DEFAULT_MAX_OPTIONS, "max-options");
	}

	public static DecisionToolProperties defaults() {
		return new DecisionToolProperties(null, null, null, null);
	}

	private static int positive(Integer value, int defaultValue, String name) {
		if (value == null)
			return defaultValue;
		if (value <= 0)
			throw new IllegalArgumentException(name + " must be positive: " + value);
		return value;
	}
}
