package dev.junyoung.omnia.memory;

import java.util.List;
import java.util.UUID;

public interface ProposalService {
	/** 검토 대기 제안. 목록에서는 evidence를 비워 둔다. */
	List<ProposalView> pending();

	/** @throws ProposalNotFoundException 없는 제안 */
	ProposalView get(UUID id);

	ProposalDetail detail(UUID id);

	/** 근거 경험을 달아 새 기억을 만드는 CREATE 제안을 만든다. 자격 증명이 든 초안은 거부한다. */
	ProposalView propose(MemoryDraft draft, List<UUID> experienceIds, boolean userAuthored);

	/** 검토 중인 제안에 근거를 추가한다. */
	void attachEvidence(UUID id, List<UUID> experienceIds);

	/** 사용자가 직접 쓴 CREATE 제안을 만들면서 승인해 한 트랜잭션에서 기억까지 만든다. */
	ProposalView proposeAndApprove(MemoryDraft draft, List<UUID> experienceIds);

	/**
	 * 관리자 확정. APPROVE는 기준 version을 검증하고 한 트랜잭션에서 적용하며, REJECT는 기억을 그대로 둔다.
	 *
	 * @throws IllegalArgumentException 잘못된 action
	 * @throws java.util.ConcurrentModificationException version이 오래됐거나 이미 처리된 경우
	 */
	void decide(UUID id, int version, String action);

	/** CREATE와 EDIT 제안만 고칠 수 있다. 버전이 올라가므로 이전 승인은 무효가 된다. */
	ProposalView revise(UUID id, int version, MemoryDraft draft);

	ProposalView revise(UUID id, int version, MemoryDraft draft, UUID agentId);
}
