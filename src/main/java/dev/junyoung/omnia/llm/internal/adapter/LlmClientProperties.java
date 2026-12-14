package dev.junyoung.omnia.llm.internal.adapter;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * LLM 호출의 공통 기본값. 지정하지 않으면 기본값을 쓴다.
 *
 * @param timeout 호출 하나의 응답 제한 시간
 * @param maxRetries 실패했을 때 같은 호출을 다시 시도하는 최대 횟수
 */
@ConfigurationProperties("omnia.llm")
public record LlmClientProperties(Duration timeout, Integer maxRetries) {

	public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(120);
	public static final int DEFAULT_MAX_RETRIES = 1;

	public LlmClientProperties {
		timeout = timeout == null ? DEFAULT_TIMEOUT : timeout;
		if (timeout.isZero() || timeout.isNegative())
			throw new IllegalArgumentException("timeout must be positive: " + timeout);
		maxRetries = maxRetries == null ? DEFAULT_MAX_RETRIES : maxRetries;
		if (maxRetries < 0)
			throw new IllegalArgumentException("max-retries must not be negative: " + maxRetries);
	}

	public static LlmClientProperties defaults() {
		return new LlmClientProperties(null, null);
	}
}
