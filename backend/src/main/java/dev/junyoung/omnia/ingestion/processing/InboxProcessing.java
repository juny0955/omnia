package dev.junyoung.omnia.ingestion.processing;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import dev.junyoung.omnia.ingestion.InboxStatus;

public interface InboxProcessing {

	/**
	 * 가장 오래된 처리 대기 항목 하나를 PROCESSING으로 바꿔 가져온다.
	 * 처리 제한 시간을 넘긴 PROCESSING 항목도 다시 가져온다. 대기 항목이 없으면 비어 있다.
	 */
	Optional<ClaimedInbox> claim();

	/** 이번 시도를 취소하고 항목을 PENDING으로 되돌린다. */
	void release(UUID inboxId);

	/** PROCESSING 항목을 COMPLETED로 확정하고 처리 결과를 기록한다. 결과는 비어 있어도 된다. */
	void complete(UUID inboxId, UUID processedBy, List<ProcessingResult> results);

	/** PROCESSING 항목을 REJECTED로 확정한다. 사유는 필수다. */
	void reject(UUID inboxId, UUID processedBy, String reason);

	/**
	 * 처리 실패를 기록한다. 시도 횟수가 남아 있으면 PENDING으로 되돌리고, 소진했으면 FAILED로 둔다.
	 *
	 * @return 실패 기록 후의 항목 상태 (PENDING 또는 FAILED)
	 */
	InboxStatus fail(UUID inboxId, UUID processedBy, String errorMessage);
}
