package dev.junyoung.omnia.runtime.internal.curator;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 큐레이터가 LLM을 부르기 전에 쓰는 판단 설정.
 *
 * @param enabled 끄면 판단 없이 모든 항목을 LLM이 처리한다
 * @param rejectBelow 보존 가치가 참일 확률이 이 값 이하이면 LLM 없이 반려한다
 */
@ConfigurationProperties("omnia.runtime.curator.decision")
public record CuratorDecisionProperties(Boolean enabled, Double rejectBelow) {

	public static final double DEFAULT_REJECT_BELOW = 0.3;

	public CuratorDecisionProperties {
		enabled = enabled == null || enabled;
		rejectBelow = rejectBelow == null ? DEFAULT_REJECT_BELOW : rejectBelow;
		if (rejectBelow < 0 || rejectBelow >= 1)
			throw new IllegalArgumentException("reject-below must be in [0, 1): " + rejectBelow);
	}

	public static CuratorDecisionProperties defaults() {
		return new CuratorDecisionProperties(null, null);
	}
}
