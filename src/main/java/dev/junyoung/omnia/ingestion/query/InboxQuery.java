package dev.junyoung.omnia.ingestion.query;

import java.util.List;
import java.util.UUID;

/** 관리 화면용 Inbox 조회. */
public interface InboxQuery {

	/** 최신 항목부터 돌려준다. */
	List<InboxSummary> list(InboxListQuery query);

	InboxStats stats();

	/**
	 * @throws dev.junyoung.omnia.ingestion.processing.InboxNotFoundException 항목이 없을 때
	 */
	InboxDetail get(UUID id);
}
