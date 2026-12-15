package dev.junyoung.omnia.decision;

import java.util.UUID;

public interface Decisions {

	/**
	 * state를 정책의 질문으로 판단한다. 임계값 해석과 후속 행동은 호출자가 정한다.
	 * 성공과 실패 모두 이력에 남지만 입력 원문은 남기지 않는다.
	 *
	 * @param agentId 에이전트 없이 호출하면 null
	 * @throws DecisionUnavailableException 판단을 얻지 못했을 때
	 */
	default <D extends Decision> D decide(Policy<D> policy, String state, UUID agentId) {
		return decide(policy, state, agentId, null);
	}

	/** @param subject 이력을 연결할 대상. 없으면 null */
	<D extends Decision> D decide(Policy<D> policy, String state, UUID agentId, Subject subject);
}
