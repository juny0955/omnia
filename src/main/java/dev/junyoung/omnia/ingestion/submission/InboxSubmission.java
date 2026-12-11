package dev.junyoung.omnia.ingestion.submission;

import java.util.Optional;
import java.util.UUID;

public interface InboxSubmission {

	/**
	 * 정보를 Inbox에 PENDING 상태로 제출한다.
	 *
	 * @return 생성된 Inbox 항목 ID
	 */
	UUID submit(InboxSubmitCommand command);

	/**
	 * 제출자가 자신이 제출한 항목의 상태를 조회한다.
	 * 항목이 없거나 다른 제출자의 것이면 구분 없이 비어 있다.
	 */
	Optional<SubmissionStatus> findStatus(UUID inboxId, UUID submittedBy);
}
