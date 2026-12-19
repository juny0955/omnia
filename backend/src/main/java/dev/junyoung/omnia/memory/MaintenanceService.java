package dev.junyoung.omnia.memory;

public interface MaintenanceService {
	/**
	 * 같은 범위의 ACTIVE 기억만 원본으로 받아 PENDING 제안을 만든다. 기억은 승인 전까지 바뀌지 않는다.
	 *
	 * @throws IllegalArgumentException 잘못된 입력, 원본이 ACTIVE가 아니거나 범위가 다름, 이미 검토 중인 원본
	 * @throws java.util.ConcurrentModificationException 원본 버전이 오래된 경우
	 */
	ProposalView create(MaintenanceRequest request);
}
