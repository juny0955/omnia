package dev.junyoung.omnia.curation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import dev.junyoung.omnia.ingestion.InboxStatus;
import dev.junyoung.omnia.ingestion.processing.ClaimedInbox;

public interface InboxCuration {

	/** 가장 오래된 처리 대기 항목 하나를 가져온다. 대기 항목이 없으면 비어 있다. */
	Optional<ClaimedInbox> claim();

	/** 이번 시도를 취소하고 항목을 PENDING으로 되돌린다. */
	void release(UUID inboxId);

	/**
	 * 변경을 순서대로 knowledge에 반영하고 항목을 COMPLETED로 확정한다. 모두 한 트랜잭션이라
	 * 하나라도 실패하면 아무것도 반영되지 않고 항목은 PROCESSING으로 남는다. 변경이 비어 있어도 된다.
	 * 앞서 만든 문서는 ref로 뒤의 변경에서 가리킬 수 있다.
	 *
	 * @throws IllegalArgumentException ref가 중복되었거나 아직 만들어지지 않은 ref를 가리킬 때
	 */
	CurationResult complete(UUID inboxId, UUID agentId, List<CurationChange> changes);

	/** 항목을 REJECTED로 확정한다. 사유는 필수다. */
	void reject(UUID inboxId, UUID agentId, String reason);

	/**
	 * 처리 실패를 기록한다. 시도 횟수가 남아 있으면 PENDING으로 되돌리고 소진했으면 FAILED로 둔다.
	 *
	 * @return 실패 기록 후의 항목 상태 (PENDING 또는 FAILED)
	 */
	InboxStatus fail(UUID inboxId, UUID agentId, String errorMessage);
}
