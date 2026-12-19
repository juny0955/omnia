package dev.junyoung.omnia.memory.learning;

import java.util.List;

/** 모델의 구조화된 제안. */
public record LearningDecision(List<Finding> findings) {

	public LearningDecision {
		findings = findings == null ? List.of() : List.copyOf(findings);
	}

	/**
	 * @param action NEW(새 후보), SUPPORT(기존 규칙의 근거), CONFLICT(기존 규칙과 충돌), EXCEPTION(기존 규칙의 예외)
	 * @param experiences 근거 경험의 ref 번호
	 * @param rule NEW가 아닐 때 대상 규칙의 ref 번호
	 * @param explicit 사용자가 지속적으로 지키라고 직접 밝힌 선호에서 나왔다고 보면 true. 에이전트의 추론이면 false
	 */
	public record Finding(String action, List<Integer> experiences, String title, String content, Integer rule,
		boolean explicit, String reason) {
	}
}
