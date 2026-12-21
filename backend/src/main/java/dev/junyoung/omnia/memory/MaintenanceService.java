package dev.junyoung.omnia.memory;

public interface MaintenanceService {
	/**
	 * 기존 기억 하나에 대한 PENDING 제안을 만든다. 기억은 승인 전까지 바뀌지 않는다.
	 *
	 * @throws IllegalArgumentException 잘못된 입력, 원본 상태가 action과 맞지 않음, 범위 변경, 이미 검토 중인 원본
	 * @throws java.util.ConcurrentModificationException 원본 버전이 오래된 경우
	 */
	ProposalView create(MaintenanceRequest request);

	/** 사용자가 직접 쓴 제안(origin ADMIN)을 만들자마자 승인해 한 트랜잭션에서 적용한다. */
	ProposalView createAndApprove(MaintenanceRequest request);
}
