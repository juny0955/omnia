package dev.junyoung.omnia.decision.internal.jev;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param apiKey 비어 있으면 판단을 호출할 수 없다
 * @param model 임계값이 모델에 따라 달라지므로 기본값은 버전을 고정한다
 * @param timeout 연결과 응답 각각의 제한 시간
 */
@ConfigurationProperties("omnia.decision.jev")
public record JevProperties(String apiKey, String baseUrl, String model, Duration timeout) {

	private static final String DEFAULT_BASE_URL = "https://api.typesafe.ai";
	private static final String DEFAULT_MODEL = "jev-1.14.0";
	private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(5);

	public JevProperties {
		baseUrl = baseUrl == null || baseUrl.isBlank() ? DEFAULT_BASE_URL : baseUrl;
		model = model == null || model.isBlank() ? null : model;
		if (timeout != null && (timeout.isZero() || timeout.isNegative())) {
			throw new IllegalArgumentException("timeout must be positive: " + timeout);
		}
	}

	public String configuredModel() { return model; }
	public Duration configuredTimeout() { return timeout; }
	@Override public String model() { return model == null ? DEFAULT_MODEL : model; }
	@Override public Duration timeout() { return timeout == null ? DEFAULT_TIMEOUT : timeout; }

	@Override
	public String toString() {
		return "JevProperties[baseUrl=" + baseUrl + ", model=" + model + ", timeout=" + timeout + "]";
	}
}
