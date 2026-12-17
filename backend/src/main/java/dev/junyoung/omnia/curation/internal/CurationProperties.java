package dev.junyoung.omnia.curation.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;

import dev.junyoung.omnia.curation.internal.executor.ToolLimits;
import dev.junyoung.omnia.curation.internal.processing.DecisionValidator;

/**
 * 큐레이션의 운영 값. 지정하지 않으면 기본값을 쓰고, 0 이하의 값은 거부한다.
 *
 * @param maxConsecutiveFailures 항목 처리가 연속으로 이만큼 실패하면 Run을 실패로 끝낸다
 * @param maxChanges 항목 하나에 대해 LLM이 제안할 수 있는 변경의 최대 개수
 */
@ConfigurationProperties("omnia.curation")
public record CurationProperties(Integer maxConsecutiveFailures, Integer maxChanges, Tools tools) {

	public static final int DEFAULT_MAX_CONSECUTIVE_FAILURES = 3;
	public static final int DEFAULT_MAX_CHANGES = 20;

	/** 항목 하나를 처리하는 동안 LLM이 읽기 도구로 가져갈 수 있는 양의 상한. */
	public record Tools(Integer maxCalls, Integer maxSearchResults, Integer maxBodyChars, Integer maxLinks,
		Integer maxTags) {

		public Tools {
			maxCalls = positive(maxCalls, 20, "max-calls");
			maxSearchResults = positive(maxSearchResults, 20, "max-search-results");
			maxBodyChars = positive(maxBodyChars, 20_000, "max-body-chars");
			maxLinks = positive(maxLinks, 50, "max-links");
			maxTags = positive(maxTags, 200, "max-tags");
		}

		public static Tools defaults() {
			return new Tools(null, null, null, null, null);
		}
	}

	public CurationProperties {
		if (maxConsecutiveFailures != null) positive(maxConsecutiveFailures, DEFAULT_MAX_CONSECUTIVE_FAILURES, "max-consecutive-failures");
		if (maxChanges != null) positive(maxChanges, DEFAULT_MAX_CHANGES, "max-changes");
		tools = tools == null ? Tools.defaults() : tools;
	}

	public Integer configuredMaxConsecutiveFailures() { return maxConsecutiveFailures; }
	public Integer configuredMaxChanges() { return maxChanges; }
	@Override public Integer maxConsecutiveFailures() { return maxConsecutiveFailures == null ? DEFAULT_MAX_CONSECUTIVE_FAILURES : maxConsecutiveFailures; }
	@Override public Integer maxChanges() { return maxChanges == null ? DEFAULT_MAX_CHANGES : maxChanges; }

	public static CurationProperties defaults() {
		return new CurationProperties(null, null, null);
	}

	public ToolLimits toolLimits() {
		return new ToolLimits(tools.maxCalls(), tools.maxSearchResults(), tools.maxBodyChars(), tools.maxLinks(),
			tools.maxTags());
	}

	public DecisionValidator decisionValidator() {
		return new DecisionValidator(maxChanges());
	}

	private static int positive(Integer value, int defaultValue, String name) {
		if (value == null)
			return defaultValue;
		if (value <= 0)
			throw new IllegalArgumentException(name + " must be positive: " + value);
		return value;
	}
}
