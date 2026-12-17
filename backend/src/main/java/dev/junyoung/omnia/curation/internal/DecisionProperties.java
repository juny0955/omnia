package dev.junyoung.omnia.curation.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/**
 * 큐레이션이 LLM을 부르기 전에 쓰는 판단 설정.
 *
 * @param rejectBelow 보존 가치가 참일 확률이 이 값 이하이면 LLM 없이 반려한다
 */
@ConfigurationProperties("omnia.curation.decision")
public record DecisionProperties(Double rejectBelow, Double domainThreshold, Double projectThreshold) {

	public static final double DEFAULT_REJECT_BELOW = 0.3;

	@ConstructorBinding
	public DecisionProperties {
		if ((domainThreshold != null && (!Double.isFinite(domainThreshold) || domainThreshold < 0 || domainThreshold > 1))
			|| (projectThreshold != null && (!Double.isFinite(projectThreshold) || projectThreshold < 0 || projectThreshold > 1)))
			throw new IllegalArgumentException("thresholds must be in [0, 1]");
		if (rejectBelow != null && (!Double.isFinite(rejectBelow) || rejectBelow < 0 || rejectBelow >= 1))
			throw new IllegalArgumentException("reject-below must be in [0, 1): " + rejectBelow);
	}

	public Double configuredRejectBelow() { return rejectBelow; }
	public Double configuredDomainThreshold() { return domainThreshold; }
	public Double configuredProjectThreshold() { return projectThreshold; }
	@Override public Double rejectBelow() { return rejectBelow == null ? DEFAULT_REJECT_BELOW : rejectBelow; }
	@Override public Double domainThreshold() { return domainThreshold == null ? 0.7 : domainThreshold; }
	@Override public Double projectThreshold() { return projectThreshold == null ? 0.7 : projectThreshold; }

	public static DecisionProperties defaults() {
		return new DecisionProperties(null, null, null);
	}
}
