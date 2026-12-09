package dev.junyoung.omnia.ingestion;

import java.util.UUID;

public interface InboxSubmission {

	/**
	 * 정보를 Inbox에 PENDING 상태로 제출한다.
	 *
	 * @return 생성된 Inbox 항목 ID
	 */
	UUID submit(InboxSubmitCommand command);
}
