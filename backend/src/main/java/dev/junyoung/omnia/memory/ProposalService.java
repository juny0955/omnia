package dev.junyoung.omnia.memory;

import java.util.List;
import java.util.UUID;

public interface ProposalService {
	/** 일반 CANDIDATE와 유지보수 PENDING 제안. 목록에서는 evidence를 비워 둔다. */
	List<ProposalView> pending();

	/** @throws ProposalNotFoundException 없거나 이미 처리된 일반 후보 */
	ProposalView get(UUID id);

	ProposalDetail detail(UUID id);

	/**
	 * 관리자 확정. APPROVE는 원본을 검증하고 한 트랜잭션에서 적용하며, REJECT는 원본을 그대로 둔다.
	 *
	 * @throws IllegalArgumentException 잘못된 action
	 * @throws java.util.ConcurrentModificationException version이 오래됐거나 이미 처리된 경우
	 */
	void decide(UUID id, int version, String action);

	/** 산출물이 하나인 제안만 고칠 수 있다. 버전이 올라가므로 이전 승인은 무효가 된다. */
	ProposalView revise(UUID id, int version, MemoryDraft draft);

	ProposalView revise(UUID id, int version, MemoryDraft draft, UUID agentId);

	/** 에이전트의 승인·거절 의견만 이력에 남긴다. 상태·내용·버전은 바뀌지 않는다. */
	ProposalView recordIntent(UUID id, int version, String action, UUID agentId);
}
