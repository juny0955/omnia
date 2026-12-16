package dev.junyoung.omnia.curation.internal.processing;

import dev.junyoung.omnia.decision.BooleanDecision;
import dev.junyoung.omnia.decision.BooleanQuestion;
import dev.junyoung.omnia.decision.Policy;

/** 큐레이션이 Inbox 항목에 쓰는 판단 기준. id는 판단 이력의 purpose라서, 질문을 바꾸면 이력이 섞이지 않게 id를 새로 짓는다. */
final class InboxPolicies {

	/** 참일 확률이 낮을수록 보존할 가치가 없는 항목이다. */
	static final Policy<BooleanDecision> RETENTION_VALUE = new Policy<>("inbox.retention-value",
		new BooleanQuestion(
			"이 글은 나중에 다시 참고할 가치가 있는 정보인가?",
			"다른 상황에서도 다시 쓸 수 있는 정보. 기술 지식, 문제의 원인과 해결, 결정과 그 이유, 프로젝트 맥락, 알게 된 제약.",
			"인사, 잡담, 짧은 응답, 의미 없는 입력, 지금 진행 상황만 알리는 말, 테스트용 문구."));

	private InboxPolicies() {
	}
}
