package dev.junyoung.omnia.decision;

import java.util.UUID;

public interface Decisions {

	/**
	 * state를 정책의 질문으로 판단한다. 임계값 해석과 후속 행동은 호출자가 정한다.
	 *
	 * @param agentId 에이전트 없이 호출하면 null
	 * @param subject 판단 대상이 따로 없으면 null
	 * @throws DecisionUnavailableException 판단을 얻지 못했을 때
	 */
	<D extends Decision> D decide(Policy<D> policy, String state, UUID agentId, Subject subject);
}
