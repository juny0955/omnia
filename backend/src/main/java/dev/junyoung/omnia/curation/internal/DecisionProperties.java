package dev.junyoung.omnia.curation.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/**
 * 큐레이션이 LLM을 부르기 전에 쓰는 판단 설정.
 *
 * @param enabled 끄면 판단 없이 모든 항목을 Knowledge로만 정리하므로 프로젝트 내용은 반려될 수 있다
 * @param rejectBelow 보존 가치가 참일 확률이 이 값 이하이면 LLM 없이 반려한다
 */
@ConfigurationProperties("omnia.curation.decision")
public record DecisionProperties(Boolean enabled, Double rejectBelow, Double domainThreshold, Double projectThreshold) {

	public static final double DEFAULT_REJECT_BELOW = 0.3;

	@ConstructorBinding
	public DecisionProperties {
		enabled = enabled == null || enabled;
		rejectBelow = rejectBelow == null ? DEFAULT_REJECT_BELOW : rejectBelow;
		domainThreshold = domainThreshold == null ? 0.7 : domainThreshold;
		projectThreshold = projectThreshold == null ? 0.7 : projectThreshold;
		if (!Double.isFinite(domainThreshold) || domainThreshold < 0 || domainThreshold > 1
			|| !Double.isFinite(projectThreshold) || projectThreshold < 0 || projectThreshold > 1)
			throw new IllegalArgumentException("thresholds must be in [0, 1]");
		if (rejectBelow < 0 || rejectBelow >= 1)
			throw new IllegalArgumentException("reject-below must be in [0, 1): " + rejectBelow);
	}

	public DecisionProperties(Boolean enabled, Double rejectBelow) {
		this(enabled, rejectBelow, null, null);
	}

	public static DecisionProperties defaults() {
		return new DecisionProperties(null, null);
	}
}
